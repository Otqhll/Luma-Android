package org.telegram.lumaassistant;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.DragEvent;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.textclassifier.TextClassifier;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BackDrawable;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CustomUiDrawHelper;
import org.telegram.ui.LumaSettingsSurface;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Standalone assistant. Only explicitly confirmed cloud prompts leave this screen. */
public final class AssistantActivity extends BaseFragment {
    private enum Work { IDLE, DOWNLOAD, DELETE, GENERATE, CLOUD }
    private static final int CLOUD_PROMPT_CHARS = 4_000;
    private static final String SETTINGS_INSTRUCTION =
            "For the next request, suggest at most one Luma visual setting. "
            + "Output only a JSON object with setting and enabled, like "
            + "{\"setting\":\"compact_unread_badges\",\"enabled\":true}. "
            + "Allowed names: compact_unread_badges (compact unread counters), "
            + "hide_home_stories (collapse the stories row; avatars stay visible, so this does not remove stories), compact_chat_stickers (smaller chat stickers). "
            + "Return {} if none matches. Do not claim that any setting was changed.";

    private final boolean cloud;
    private final AssistantConversations conversations = new AssistantConversations();
    private boolean settingsMode;
    private AssistantSettingsProposal.Proposal pendingSetting;
    private Button selectChat, newChat, deleteChat, settingsModeButton, reviewSetting;
    private LinearLayout transcript;
    private View transcriptCard;
    private View examplesHint, examplesRow;
    private TextView promptHeading;
    private TextView cloudPrivacy;
    private TextView chatNotice;
    private final ArrayList<Runnable> transcriptPalettePainters = new ArrayList<>();
    private ScrollView assistantScroll;
    private long historyUserId;
    private WorkerAssistantClient.Call cloudCall;
    private Runnable cloudTimeout;
    private ExecutorService cloudWorker;
    private Button offline;

    public AssistantActivity(int account) {
        this(account, true);
    }

    private AssistantActivity(int account, boolean cloud) {
        setCurrentAccount(account);
        this.cloud = cloud;
    }

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService fileWorker = Executors.newSingleThreadExecutor();
    private ModelStore modelStore;
    private ModelSpec downloadChoice;
    private ModelSpec installed;
    private LocalTextEngine engine;
    private LocalTextEngine.Task inference;
    private ModelDownloadGate cancellation;
    private Work work = Work.IDLE;
    private long epoch;
    private boolean destroyed;
    private boolean supported;
    private LocalTextEngine.Reason deviceIssue;

    private Button download;
    private Button modelChoice;
    private TextView modelSummary;
    private TextView installedSummary;
    private int promptCharLimit;
    private Button remove;
    private Button generate;
    private Button downloadStop;
    private Button generationStop;
    private Button clear;
    private final Button[] examples = new Button[3];
    private EditText prompt;
    private TextView status;
    private TextView generationStatus;
    private TextView result;
    private ProgressBar progress;
    private ProgressBar generationProgress;
    private boolean haveModel;
    private boolean hasAnswer;
    private final ArrayList<Runnable> palettePainters = new ArrayList<>();

    @Override public View createView(Context context) {
        palettePainters.clear();
        transcriptPalettePainters.clear();
        if (cloud) {
            supported = true;
        } else {
            final Context app = context.getApplicationContext();
            modelStore = new ModelStore(app.getNoBackupFilesDir());
            deviceIssue = LocalTextEngine.deviceIssue(app, ModelSpec.LITE);
            supported = deviceIssue == null;
            installed = modelStore.installedCandidate();
            if (downloadChoice == null) downloadChoice = installed == null ? ModelSpec.LITE : installed;
        }

        actionBar.setTitle(getString(cloud ? R.string.LumaCloudAssistantTitle : R.string.LumaLocalAssistantTitle));
        actionBar.setBackButtonDrawable(new BackDrawable(false));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) {
                if (id == -1) finishFragment();
            }
        });

        ScrollView scroll = new ScrollView(context);
        if (cloud) assistantScroll = scroll;
        scroll.setFillViewport(true);
        scroll.setSaveEnabled(false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // Do not feed Android's content capture service any prompt or result view state.
            scroll.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS);
        }
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(14), dp(12), dp(14), dp(24));
        content.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        scroll.addView(content, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (cloud) {
            LinearLayout introduction = card(content, R.string.LumaCloudAssistantIntro, 0);
            cloudPrivacy = paragraph(context, 0);
            add(introduction, cloudPrivacy, 6);
            selectChat = action(context, R.string.LumaCloudAssistantChatsTitle, false, this::showChats);
            newChat = action(context, R.string.LumaCloudAssistantNewChat, false, this::createChat);
            deleteChat = action(context, R.string.LumaCloudAssistantDeleteChat, false, this::confirmDeleteChat);
            settingsModeButton = action(context, R.string.LumaCloudAssistantSettingsMode, true, this::toggleSettingsMode);
            add(introduction, selectChat, 10);
            add(introduction, newChat, 6);
            chatNotice = paragraph(context, 0);
            chatNotice.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            chatNotice.setVisibility(View.GONE);
            add(introduction, chatNotice, 4);
            add(introduction, deleteChat, 6);
            add(introduction, settingsModeButton, 6);
            offline = action(context, R.string.LumaLocalAssistantTitle, false, () -> {
                if (canUseScreen() && work == Work.IDLE) {
                    presentFragment(new AssistantActivity(getCurrentAccount(), false));
                }
            });
            add(introduction, offline, 8);
        } else {
            LinearLayout introduction = card(content, R.string.LumaLocalAssistantPrivateTitle, 0);
            add(introduction, paragraph(context, R.string.LumaLocalAssistantPrivacy), 6);

            LinearLayout model = card(content, R.string.LumaLocalAssistantModelTitle, 10);
            status = paragraph(context, 0);
            paintWithTheme(() -> status.setTextColor(surfaceText()));
            status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            add(model, status, 6);
            installedSummary = paragraph(context, 0);
            paintWithTheme(() -> installedSummary.setTextColor(surfaceText()));
            add(model, installedSummary, 6);
            modelChoice = action(context, R.string.LumaLocalAssistantChooseModel, false, this::chooseModel);
            add(model, modelChoice, 10);
            modelSummary = paragraph(context, 0);
            modelSummary.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            add(model, modelSummary, 6);
            add(model, paragraph(context, R.string.LumaLocalAssistantSource), 6);
            download = action(context, R.string.LumaLocalAssistantDownload, true, this::downloadModel);
            remove = action(context, R.string.LumaLocalAssistantDelete, false, this::confirmDeleteModel);
            downloadStop = action(context, R.string.LumaLocalAssistantStopDownload, false, this::stopCurrent);
            add(model, download, 10);
            add(model, remove, 6);

            progress = new ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal);
            progress.setMax(100);
            progress.setContentDescription(getString(R.string.LumaLocalAssistantDownloadProgress));
            paintWithTheme(() -> progress.setProgressTintList(ColorStateList.valueOf(accentOnSurface())));
            add(model, progress, 4);
            add(model, downloadStop, 6);
        }

        if (cloud) {
            LinearLayout history = card(content, R.string.LumaCloudAssistantChatsTitle, 10);
            transcriptCard = history;
            transcript = new LinearLayout(context);
            transcript.setOrientation(LinearLayout.VERTICAL);
            add(history, transcript, 6);
        }

        LinearLayout entry = card(content, R.string.LumaLocalAssistantPromptTitle, 10);
        promptHeading = (TextView) entry.getChildAt(0);
        prompt = new EditText(context) {
            @Override public boolean onTextContextMenuItem(int id) {
                if (id == android.R.id.paste || id == android.R.id.pasteAsPlainText) return false;
                return super.onTextContextMenuItem(id);
            }

            @Override public boolean onDragEvent(DragEvent event) {
                return false;
            }
        };
        paintWithTheme(() -> {
            prompt.setTextColor(surfaceText());
            prompt.setHintTextColor(surfaceSecondary());
            prompt.setBackgroundTintList(ColorStateList.valueOf(accentOnSurface()));
        });
        prompt.setHint(getString(R.string.LumaLocalAssistantPromptHint));
        prompt.setTextSize(16);
        prompt.setMinLines(3);
        prompt.setMaxLines(8);
        prompt.setGravity(Gravity.TOP | Gravity.START);
        prompt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        prompt.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        promptCharLimit = 0;
        prompt.setSaveEnabled(false);
        prompt.setFreezesText(false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            prompt.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
            prompt.setTextClassifier(TextClassifier.NO_OP);
        }
        prompt.setId(View.generateViewId());
        promptHeading.setLabelFor(prompt.getId());
        add(entry, prompt, 5);

        examplesHint = paragraph(context, cloud ? R.string.LumaCloudAssistantExampleHint : R.string.LumaLocalAssistantExampleHint);
        add(entry, examplesHint, 8);
        LinearLayout exampleRow = new LinearLayout(context);
        examplesRow = exampleRow;
        final var configuration = context.getResources().getConfiguration();
        boolean stack = configuration.fontScale >= 1.3f || configuration.screenWidthDp < 350;
        exampleRow.setOrientation(stack ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        add(entry, exampleRow, 4);
        addExample(context, exampleRow, stack, 0, R.string.LumaLocalAssistantExamplePlan, R.string.LumaLocalAssistantExamplePlanText);
        addExample(context, exampleRow, stack, 1, R.string.LumaLocalAssistantExampleIdeas, R.string.LumaLocalAssistantExampleIdeasText);
        addExample(context, exampleRow, stack, 2, R.string.LumaLocalAssistantExampleRewrite, R.string.LumaLocalAssistantExampleRewriteText);

        generate = action(context, cloud ? R.string.LumaCloudAssistantSend : R.string.LumaLocalAssistantGenerate,
                true, cloud ? this::confirmCloudSend : this::generateAnswer);
        generationStop = action(context, R.string.LumaLocalAssistantStopAnswer, false, this::stopCurrent);
        clear = action(context, cloud ? R.string.LumaCloudAssistantClear : R.string.LumaLocalAssistantClear, false,
                this::clearCurrentEntry);
        add(entry, generate, 10);
        add(entry, generationStop, 5);
        add(entry, clear, 5);
        prompt.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                onComposerChanged(s);
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        LinearLayout answer = card(content, R.string.LumaLocalAssistantResultTitle, 10);
        generationStatus = paragraph(context, 0);
        generationStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(answer, generationStatus, 6);
        generationProgress = new ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal);
        generationProgress.setIndeterminate(true);
        generationProgress.setContentDescription(getString(cloud ? R.string.LumaCloudAssistantWorking : R.string.LumaLocalAssistantWorking));
        paintWithTheme(() -> generationProgress.setIndeterminateTintList(ColorStateList.valueOf(accentOnSurface())));
        add(answer, generationProgress, 4);
        result = paragraph(context, 0);
        result.setTextSize(16);
        paintWithTheme(() -> result.setTextColor(surfaceText()));
        result.setSaveEnabled(false);
        add(answer, result, 6);
        if (cloud) {
            reviewSetting = action(context, R.string.LumaCloudAssistantReviewSetting, true, this::confirmApplySetting);
            add(answer, reviewSetting, 8);
            synchronizeCloudIdentity();
            renderCloudTranscript();
        }
        clearComposer();
        setInitialStatus();
        render();
        return fragmentView = LumaSettingsSurface.wrap(this, scroll);
    }

    private void paintWithTheme(Runnable painter) {
        palettePainters.add(painter);
        painter.run();
    }

    @Override public void onThemeColorsChanged() {
        super.onThemeColorsChanged();
        // Theme moment-to-moment updates recolor the existing transcript views in place.
        for (Runnable painter : palettePainters) painter.run();
        for (Runnable painter : transcriptPalettePainters) painter.run();
    }

    private int pageColor() {
        return ColorUtils.setAlphaComponent(getThemedColor(Theme.key_windowBackgroundGray), 255);
    }

    private int surfaceColor() {
        return ColorUtils.setAlphaComponent(getThemedColor(Theme.key_windowBackgroundWhite), 255);
    }

    private int surfaceText() {
        return CustomUiDrawHelper.readableText(getThemedColor(Theme.key_windowBackgroundWhiteBlackText), surfaceColor());
    }

    private int surfaceSecondary() {
        return CustomUiDrawHelper.readableText(getThemedColor(Theme.key_windowBackgroundWhiteGrayText2), surfaceColor());
    }

    private int accentOnSurface() {
        return CustomUiDrawHelper.readableText(
                CustomUiConfig.getEffectiveAccent(getThemedColor(Theme.key_featuredStickers_addButton)), surfaceColor());
    }

    private LinearLayout card(LinearLayout parent, int title, int gap) {
        LinearLayout card = new LinearLayout(parent.getContext());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(15), dp(14), dp(15), dp(14));
        GradientDrawable surface = new GradientDrawable();
        surface.setCornerRadius(dp(18));
        card.setBackground(surface);
        paintWithTheme(() -> surface.setColor(surfaceColor()));
        TextView heading = paragraph(parent.getContext(), title);
        heading.setTextSize(17);
        paintWithTheme(() -> heading.setTextColor(surfaceText()));
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            heading.setAccessibilityHeading(true);
        }
        add(card, heading, 0);
        add(parent, card, gap);
        return card;
    }

    private TextView paragraph(Context context, int label) {
        TextView view = new TextView(context);
        view.setTextSize(14);
        paintWithTheme(() -> view.setTextColor(surfaceSecondary()));
        if (label != 0) view.setText(getString(label));
        return view;
    }

    private Button action(Context context, int label, boolean primary, Runnable callback) {
        Button button = new Button(context);
        button.setAllCaps(false);
        button.setText(getString(label));
        button.setTextSize(14);
        button.setMinHeight(dp(48));
        button.setMinimumHeight(dp(48));
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setPadding(dp(6), dp(9), dp(6), dp(9));
        paintWithTheme(() -> {
            final int fill = primary ? accentOnSurface() : pageColor();
            int ink = CustomUiDrawHelper.readableText(
                    primary ? CustomUiDrawHelper.contrastText(fill) : surfaceText(), fill);
            int disabledInk = CustomUiDrawHelper.readableText(surfaceSecondary(), pageColor());
            button.setTextColor(new ColorStateList(
                    new int[][] { {-android.R.attr.state_enabled}, {} }, new int[] { disabledInk, ink }));
            GradientDrawable background = new GradientDrawable();
            background.setCornerRadius(dp(12));
            background.setColor(fill);
            background.setTintList(new ColorStateList(
                    new int[][] { {-android.R.attr.state_enabled}, {} }, new int[] { pageColor(), fill }));
            button.setBackground(new android.graphics.drawable.RippleDrawable(
                    ColorStateList.valueOf(ColorUtils.setAlphaComponent(ink, 36)), background, null));
        });
        button.setOnClickListener(v -> callback.run());
        return button;
    }

    private void addExample(Context context, LinearLayout row, boolean stack, int index, int title, int example) {
        Button button = action(context, title, false, () -> fillExample(example));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                stack ? ViewGroup.LayoutParams.MATCH_PARENT : 0, ViewGroup.LayoutParams.WRAP_CONTENT, stack ? 0f : 1f);
        if (index > 0) {
            if (stack) params.topMargin = dp(4);
            else params.setMarginStart(dp(5));
        }
        row.addView(button, params);
        examples[index] = button;
    }

    /** Plain original sample text only. Never replaces a draft or invokes inference. */
    private void fillExample(int example) {
        if (!canUseScreen() || !supported || work != Work.IDLE || prompt == null || prompt.length() != 0) return;
        prompt.setText(getString(example));
        prompt.setSelection(prompt.length());
        setGenerationStatus(cloud ? R.string.LumaCloudAssistantExampleInserted : R.string.LumaLocalAssistantExampleInserted);
    }

    private static void add(LinearLayout parent, View child, int marginTop) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(marginTop);
        parent.addView(child, params);
    }

    private void setInitialStatus() {
        if (cloud) return; // The online screen does not initialize the offline model store.
        if (!supported) setStatus(inferenceError(deviceIssue));
        else if (modelStore.installedCandidate() != null) setStatus(R.string.LumaLocalAssistantModelReady);
        else if (modelStore.hasModelFile()) setStatus(R.string.LumaLocalAssistantBadModel);
        else setStatus(R.string.LumaLocalAssistantNoModel);
    }

    private void setStatus(int resource) {
        if (status != null) status.setText(getString(resource));
    }

    private void setGenerationStatus(int resource) {
        if (generationStatus == null) return;
        generationStatus.setText(resource == 0 ? "" : getString(resource));
        generationStatus.setVisibility(resource == 0 ? View.GONE : View.VISIBLE);
    }

    private void onComposerChanged(CharSequence newDraft) {
        if (cloud && !settingsMode) conversations.setDraft(newDraft.toString());
        if (cloud && settingsMode && newDraft.length() != 0 && pendingSetting != null) {
            // A suggestion belongs to the previous request, not the next draft.
            pendingSetting = null;
            hasAnswer = false;
            result.setText("");
            setGenerationStatus(0);
            render();
        } else {
            refreshEntryControls();
        }
    }

    private void clearCurrentEntry() {
        if (!canUseScreen() || work != Work.IDLE) return;
        if (cloud) {
            synchronizeCloudIdentity();
            if (!settingsMode && !conversations.transcript().isEmpty()) {
                final long chatId = conversations.activeId();
                final long userId = historyUserId;
                final long ticket = epoch;
                showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                        .setTitle(getString(R.string.LumaCloudAssistantClear))
                        .setMessage(getString(R.string.LumaCloudAssistantClearConfirm))
                        .setNegativeButton(getString(R.string.Cancel), null)
                        .setPositiveButton(getString(R.string.LumaCloudAssistantClear), (dialog, which) -> {
                            if (!canUseScreen() || work != Work.IDLE || settingsMode || ticket != epoch) return;
                            synchronizeCloudIdentity();
                            if (userId != historyUserId || chatId != conversations.activeId()) return;
                            conversations.clearActive();
                            resetCloudEntry();
                        }).create());
                return;
            }
        }
        clearComposer();
        setGenerationStatus(0);
        render();
    }

    private void refreshEntryControls() {
        if (prompt == null || generate == null || clear == null) return;
        boolean idle = work == Work.IDLE;
        boolean empty = prompt.length() == 0;
        boolean valid = cloud ? AssistantConversations.hasPromptContent(prompt.getText()) : !empty;
        generate.setEnabled(idle && supported && (cloud || haveModel) && valid);
        clear.setEnabled(idle && (!empty || hasAnswer || (cloud && !settingsMode && !conversations.transcript().isEmpty())));
        for (Button example : examples) {
            if (example != null) example.setEnabled(supported && idle && empty);
        }
    }

    private void render() {
        if (cloud) {
            if (prompt == null) return;
            if (promptCharLimit != CLOUD_PROMPT_CHARS) {
                promptCharLimit = CLOUD_PROMPT_CHARS;
                prompt.setFilters(new InputFilter[] { new InputFilter.LengthFilter(CLOUD_PROMPT_CHARS) });
            }
            boolean waiting = work == Work.CLOUD;
            cloudPrivacy.setText(cloudDisclosure());
            selectChat.setText(localized(R.string.LumaCloudAssistantActiveChat, activeChatTitle()));
            clear.setText(getString(settingsMode || conversations.transcript().isEmpty()
                    ? R.string.LumaLocalAssistantClear : R.string.LumaCloudAssistantClear));
            selectChat.setVisibility(settingsMode ? View.GONE : View.VISIBLE);
            newChat.setVisibility(settingsMode ? View.GONE : View.VISIBLE);
            if (settingsMode) setChatNotice(0);
            deleteChat.setVisibility(settingsMode ? View.GONE : View.VISIBLE);
            transcriptCard.setVisibility(settingsMode ? View.GONE : View.VISIBLE);
            selectChat.setEnabled(!waiting);
            newChat.setEnabled(!waiting);
            deleteChat.setEnabled(!waiting);
            settingsModeButton.setText(getString(settingsMode ? R.string.LumaCloudAssistantBackToChats : R.string.LumaCloudAssistantSettingsMode));
            settingsModeButton.setEnabled(!waiting);
            promptHeading.setText(getString(settingsMode ? R.string.LumaCloudAssistantSettingsMode : R.string.LumaLocalAssistantPromptTitle));
            prompt.setHint(getString(settingsMode ? R.string.LumaCloudAssistantSettingsHint : R.string.LumaLocalAssistantPromptHint));
            examplesHint.setVisibility(settingsMode ? View.GONE : View.VISIBLE);
            examplesRow.setVisibility(settingsMode ? View.GONE : View.VISIBLE);
            result.setVisibility(settingsMode && hasAnswer ? View.VISIBLE : View.GONE);
            reviewSetting.setVisibility(settingsMode && pendingSetting != null ? View.VISIBLE : View.GONE);
            reviewSetting.setEnabled(!waiting);
            prompt.setEnabled(!waiting);
            offline.setEnabled(!waiting);
            generationStop.setVisibility(waiting ? View.VISIBLE : View.GONE);
            generationProgress.setVisibility(waiting ? View.VISIBLE : View.GONE);
            refreshEntryControls();
            return;
        }
        if (status == null) return;
        final boolean idle = work == Work.IDLE;
        installed = modelStore.installedCandidate();
        haveModel = installed != null;
        boolean anyFile = modelStore.hasModelFile();
        installedSummary.setText(installed == null
                ? getString(anyFile ? R.string.LumaLocalAssistantUnknownInstalled : R.string.LumaLocalAssistantNoInstalled)
                : localized(R.string.LumaLocalAssistantInstalledChoice, name(installed)));
        modelChoice.setText(localized(R.string.LumaLocalAssistantDownloadChoice, name(downloadChoice)));
        modelChoice.setEnabled(idle && supported);
        boolean compatible = getParentActivity() != null &&
                LocalTextEngine.deviceIssue(getParentActivity().getApplicationContext(), downloadChoice) == null;
        String description = getString(description(downloadChoice));
        if (!compatible && supported) description += "\n" + getString(R.string.LumaLocalAssistantTierUnavailable);
        modelSummary.setText(description);
        remove.setVisibility(anyFile ? View.VISIBLE : View.GONE);
        remove.setEnabled(idle);
        download.setVisibility(supported && compatible && installed != downloadChoice
                && work != Work.DOWNLOAD ? View.VISIBLE : View.GONE);
        download.setEnabled(idle);
        download.setText(localized(R.string.LumaLocalAssistantDownloadSize, getString(size(downloadChoice))));
        final int chars = installed == null ? ModelSpec.LITE.promptChars : installed.promptChars;
        if (chars != promptCharLimit) {
            promptCharLimit = chars;
            // Do not truncate an existing draft when switching to a smaller profile.
            prompt.setFilters(new InputFilter[] { new InputFilter.LengthFilter(chars) });
        }
        prompt.setEnabled(supported && idle);
        downloadStop.setVisibility(work == Work.DOWNLOAD ? View.VISIBLE : View.GONE);
        downloadStop.setEnabled(cancellation == null || cancellation.isActive());
        generationStop.setVisibility(work == Work.GENERATE ? View.VISIBLE : View.GONE);
        progress.setVisibility(work == Work.DOWNLOAD ? View.VISIBLE : View.GONE);
        generationProgress.setVisibility(work == Work.GENERATE ? View.VISIBLE : View.GONE);
        refreshEntryControls();
    }

    private boolean canUseScreen() {
        // A passcode overlay can lock the app without pausing this fragment.
        return !destroyed && !isPaused && getParentActivity() != null && isLastFragment()
                && (!cloud || !ApplicationLoader.mainInterfacePaused
                        && !SharedConfig.appLocked && !SharedConfig.isWaitingForPasscodeEnter);
    }

    private static String localized(int template, String value) {
        return LocaleController.formatString(template, value);
    }

    private static String name(ModelSpec spec) {
        return getString(switch (spec) {
            case LITE -> R.string.LumaLocalAssistantLite;
            case FLAGSHIP -> R.string.LumaLocalAssistantFlagship;
            case ULTRA -> R.string.LumaLocalAssistantUltra;
        });
    }

    private static int size(ModelSpec spec) {
        return switch (spec) {
            case LITE -> R.string.LumaLocalAssistantLiteSize;
            case FLAGSHIP, ULTRA -> R.string.LumaLocalAssistantLargeSize;
        };
    }

    private static int description(ModelSpec spec) {
        return switch (spec) {
            case LITE -> R.string.LumaLocalAssistantLiteDetail;
            case FLAGSHIP -> R.string.LumaLocalAssistantFlagshipDetail;
            case ULTRA -> R.string.LumaLocalAssistantUltraDetail;
        };
    }

    private void chooseModel() {
        if (!canUseScreen() || !supported || work != Work.IDLE) return;
        ModelSpec[] options = ModelSpec.values();
        CharSequence[] labels = new CharSequence[options.length];
        for (int i = 0; i < options.length; i++) labels[i] = name(options[i]) + " · " + getString(size(options[i]));
        showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                .setTitle(getString(R.string.LumaLocalAssistantChooseModel))
                .setItems(labels, (dialog, index) -> {
                    if (!canUseScreen() || work != Work.IDLE || index < 0 || index >= options.length) return;
                    downloadChoice = options[index];
                    render(); // Selection changes only this screen; no fetch, delete or runtime switch.
                })
                .setNegativeButton(getString(R.string.Cancel), null)
                .create());
    }

    private void downloadModel() {
        if (!canUseScreen() || !supported || work != Work.IDLE || modelStore.installedCandidate() == downloadChoice) return;
        ModelSpec requested = downloadChoice;
        ModelStore.Replacement snapshot = modelStore.snapshotForReplacement();
        if (!snapshot.hasFile()) {
            beginDownload(requested, snapshot, false);
            return;
        }
        showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                .setTitle(getString(R.string.LumaLocalAssistantReplaceTitle))
                .setMessage(localized(R.string.LumaLocalAssistantReplaceConfirm, name(requested)))
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.LumaLocalAssistantDownload), (dialog, which) ->
                        beginDownload(requested, snapshot, true))
                .create());
    }

    private void beginDownload(ModelSpec requested, ModelStore.Replacement snapshot, boolean confirmed) {
        if (!canUseScreen() || work != Work.IDLE || downloadChoice != requested
                || modelStore.installedCandidate() == requested
                || LocalTextEngine.deviceIssue(getParentActivity().getApplicationContext(), requested) != null) return;
        final ModelDownloadGate token = new ModelDownloadGate();
        final long ticket = ++epoch;
        final ModelStore store = modelStore;
        cancellation = token;
        work = Work.DOWNLOAD;
        progress.setProgress(0);
        setStatus(R.string.LumaLocalAssistantDownloading);
        render();
        fileWorker.execute(() -> {
            int outcome = R.string.LumaLocalAssistantModelReady;
            try {
                store.download(requested, snapshot, confirmed, token, percent -> ui.post(() -> {
                    if (ticket == epoch && work == Work.DOWNLOAD && !destroyed) progress.setProgress(percent);
                }));
            } catch (ModelStore.Failure error) {
                outcome = downloadError(error.problem);
            } catch (IOException | RuntimeException error) {
                outcome = R.string.LumaLocalAssistantStorage;
            }
            final int message = outcome;
            ui.post(() -> finishWork(ticket, message));
        });
    }

    private static int downloadError(ModelStore.Problem cause) {
        return switch (cause) {
            case BUSY -> R.string.LumaLocalAssistantBusy;
            case NO_SPACE -> R.string.LumaLocalAssistantNoSpace;
            case INTEGRITY -> R.string.LumaLocalAssistantBadDownload;
            case CANCELED -> R.string.LumaLocalAssistantStopped;
            case NETWORK -> R.string.LumaLocalAssistantNetwork;
            case STORAGE -> R.string.LumaLocalAssistantStorage;
            case REPLACEMENT_CHANGED -> R.string.LumaLocalAssistantModelChanged;
        };
    }

    private void confirmDeleteModel() {
        if (!canUseScreen() || work != Work.IDLE || !modelStore.hasModelFile()) return;
        ModelStore.Replacement snapshot = modelStore.snapshotForReplacement();
        if (!snapshot.hasFile()) return;
        showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                .setTitle(getString(R.string.LumaLocalAssistantDelete))
                .setMessage(getString(R.string.LumaLocalAssistantDeleteConfirm))
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.Delete), (dialog, which) -> deleteModel(snapshot))
                .create());
    }

    private void deleteModel(ModelStore.Replacement snapshot) {
        if (!canUseScreen() || work != Work.IDLE) return;
        final long ticket = ++epoch;
        final ModelStore store = modelStore;
        work = Work.DELETE;
        render();
        fileWorker.execute(() -> {
            int outcome = R.string.LumaLocalAssistantNoModel;
            try {
                store.delete(snapshot);
            } catch (ModelStore.Failure error) {
                outcome = downloadError(error.problem);
            } catch (IOException | RuntimeException error) {
                outcome = R.string.LumaLocalAssistantStorage;
            }
            final int message = outcome;
            ui.post(() -> finishWork(ticket, message));
        });
    }

    private String cloudDisclosure() {
        return localized(settingsMode ? R.string.LumaCloudAssistantSettingsPrivacy : R.string.LumaCloudAssistantPrivacy,
                WorkerAssistantClient.ENDPOINT);
    }

    private String chatTitle(AssistantConversations.Summary summary) {
        return summary.title().isEmpty()
                ? localized(R.string.LumaCloudAssistantUntitledChat, Long.toString(summary.id()))
                : summary.id() + " · " + summary.title();
    }

    private String activeChatTitle() {
        long id = conversations.activeId();
        for (AssistantConversations.Summary summary : conversations.summaries()) {
            if (summary.id() == id) return chatTitle(summary);
        }
        return getString(R.string.LumaCloudAssistantChatsTitle);
    }

    private void synchronizeCloudIdentity() {
        long currentId = getUserConfig().getClientUserId();
        if (historyUserId != currentId) {
            historyUserId = currentId;
            conversations.reset();
            setChatNotice(0);
            clearComposer();
            renderCloudTranscript();
        }
    }

    private void renderCloudTranscript() {
        if (transcript == null) return;
        transcript.removeAllViews();
        transcriptPalettePainters.clear();
        List<WorkerAssistantClient.Message> messages = conversations.transcript();
        if (messages.isEmpty()) {
            TextView empty = new TextView(transcript.getContext());
            // Telegram stores these strings in locale assets, not in the release resource table.
            empty.setText(getString(R.string.LumaCloudAssistantEmptyChat));
            paintTranscript(() -> empty.setTextColor(surfaceSecondary()));
            add(transcript, empty, 4);
            return;
        }
        for (WorkerAssistantClient.Message message : messages) {
            boolean fromUser = "user".equals(message.role());
            LinearLayout bubble = new LinearLayout(transcript.getContext());
            bubble.setOrientation(LinearLayout.VERTICAL);
            bubble.setPadding(dp(12), dp(8), dp(12), dp(9));
            GradientDrawable fill = new GradientDrawable();
            fill.setCornerRadius(dp(12));
            bubble.setBackground(fill);
            TextView label = new TextView(transcript.getContext());
            label.setText(getString(fromUser ? R.string.LumaCloudAssistantYou : R.string.LumaCloudAssistantReplyLabel));
            label.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            add(bubble, label, 0);
            TextView text = new TextView(transcript.getContext());
            text.setText(message.content());
            text.setTextSize(15);
            text.setSaveEnabled(false);
            add(bubble, text, 4);
            paintTranscript(() -> {
                int background = fromUser ? pageColor()
                        : ColorUtils.blendARGB(surfaceColor(), accentOnSurface(), .08f);
                fill.setColor(background);
                label.setTextColor(CustomUiDrawHelper.readableText(surfaceSecondary(), background));
                text.setTextColor(CustomUiDrawHelper.readableText(surfaceText(), background));
            });
            add(transcript, bubble, 7);
        }
    }

    private void paintTranscript(Runnable painter) {
        transcriptPalettePainters.add(painter);
        painter.run();
    }

    private void setChatNotice(int resource) {
        if (chatNotice == null) return;
        chatNotice.setText(resource == 0 ? "" : getString(resource));
        chatNotice.setVisibility(resource == 0 ? View.GONE : View.VISIBLE);
    }

    private void showChats() {
        if (!canUseScreen() || work != Work.IDLE || settingsMode) return;
        synchronizeCloudIdentity();
        List<AssistantConversations.Summary> options = conversations.summaries();
        String[] labels = new String[options.size()];
        for (int i = 0; i < options.size(); i++) {
            AssistantConversations.Summary summary = options.get(i);
            String title = chatTitle(summary);
            labels[i] = summary.id() == conversations.activeId()
                    ? localized(R.string.LumaCloudAssistantCurrentChatOption, title) : title;
        }
        showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                .setTitle(getString(R.string.LumaCloudAssistantChatsTitle))
                .setItems(labels, (dialog, index) -> {
                    if (!canUseScreen() || work != Work.IDLE || settingsMode) return;
                    synchronizeCloudIdentity();
                    if (index < 0 || index >= options.size()) return;
                    long target = options.get(index).id();
                    if (target != conversations.activeId() && conversations.select(target)) resetCloudEntry();
                })
                .setNegativeButton(getString(R.string.Cancel), null)
                .create());
    }

    private void createChat() {
        if (!canUseScreen() || work != Work.IDLE || settingsMode) return;
        synchronizeCloudIdentity();
        if (conversations.create() != 0) resetCloudEntry();
        else setChatNotice(R.string.LumaCloudAssistantTooManyChats);
    }

    private void confirmDeleteChat() {
        if (!canUseScreen() || work != Work.IDLE || settingsMode) return;
        synchronizeCloudIdentity();
        long target = conversations.activeId();
        showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                .setTitle(getString(R.string.LumaCloudAssistantDeleteChat))
                .setMessage(localized(R.string.LumaCloudAssistantDeleteChatConfirm, activeChatTitle()))
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.Delete), (dialog, which) -> {
                    if (!canUseScreen() || work != Work.IDLE || settingsMode) return;
                    synchronizeCloudIdentity();
                    if (conversations.delete(target)) resetCloudEntry();
                }).create());
    }

    private void toggleSettingsMode() {
        if (!canUseScreen() || work != Work.IDLE) return;
        synchronizeCloudIdentity();
        settingsMode = !settingsMode;
        resetCloudEntry();
    }

    private void revealCloudAnswer() {
        if (assistantScroll == null || transcript == null || transcript.getChildCount() == 0) return;
        final ScrollView scroll = assistantScroll;
        final View answer = transcript.getChildAt(transcript.getChildCount() - 1);
        final long chat = conversations.activeId();
        scroll.post(() -> {
            if (assistantScroll != scroll || !canUseScreen() || settingsMode
                    || conversations.activeId() != chat || answer.getParent() != transcript
                    || !(transcript.getParent() instanceof View card)) return;
            scroll.smoothScrollTo(0, Math.max(0, card.getTop() + transcript.getTop() + answer.getTop() - dp(12)));
        });
    }

    private void resetCloudEntry() {
        setChatNotice(0);
        // Snapshot the incoming draft before the TextWatcher observes the programmatic clear.
        String draft = settingsMode ? "" : conversations.draft();
        clearComposer();
        if (!draft.isEmpty()) {
            prompt.setText(draft);
            prompt.setSelection(prompt.length());
        }
        setGenerationStatus(0);
        renderCloudTranscript();
        render();
    }

    private void confirmCloudSend() {
        if (!canUseScreen() || work != Work.IDLE) return;
        synchronizeCloudIdentity();
        String text = prompt.getText().toString().trim();
        if (!AssistantConversations.hasPromptContent(text)) {
            setGenerationStatus(R.string.LumaLocalAssistantEnterPrompt);
            return;
        }
        long chatId = conversations.activeId();
        long userId = historyUserId;
        boolean wizard = settingsMode;
        AndroidUtilities.hideKeyboard(prompt);
        showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                .setTitle(getString(R.string.LumaCloudAssistantConfirmTitle))
                .setMessage(cloudDisclosure())
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.LumaCloudAssistantSend),
                        (dialog, which) -> sendCloudPrompt(text, chatId, userId, wizard))
                .create());
    }

    private void sendCloudPrompt(String text, long chatId, long userId, boolean wizard) {
        if (!canUseScreen() || work != Work.IDLE || wizard != settingsMode
                || !AssistantConversations.hasPromptContent(text)) return;
        synchronizeCloudIdentity();
        if (userId != historyUserId || chatId != conversations.activeId()) return;
        final int account = getCurrentAccount();
        // In the wizard we send only the fixed instructions and the one request, never history.
        List<WorkerAssistantClient.Message> messages = wizard ? java.util.Collections.singletonList(
                new WorkerAssistantClient.Message("user", SETTINGS_INSTRUCTION + "\n\nRequest: " + text))
                : conversations.request(text);
        final WorkerAssistantClient.Call call = WorkerAssistantClient.newCall(userId, messages);
        final long ticket = ++epoch;
        cloudCall = call;
        work = Work.CLOUD;
        pendingSetting = null;
        hasAnswer = false;
        result.setText("");
        setGenerationStatus(R.string.LumaCloudAssistantWorking);
        render();
        cloudTimeout = () -> {
            if (ticket != epoch || destroyed || work != Work.CLOUD) return;
            cancelCloud();
            finishCloud(ticket, account, userId, chatId, wizard, text,
                    new WorkerAssistantClient.Result(WorkerAssistantClient.TIMEOUT, null, null));
        };
        ui.postDelayed(cloudTimeout, WorkerAssistantClient.TIMEOUT_MILLIS);
        if (cloudWorker == null) cloudWorker = Executors.newSingleThreadExecutor();
        cloudWorker.execute(() -> {
            final WorkerAssistantClient.Result response = call.execute();
            ui.post(() -> finishCloud(ticket, account, userId, chatId, wizard, text, response));
        });
    }

    private void finishCloud(long ticket, int account, long userId, long chatId, boolean wizard, String text,
            WorkerAssistantClient.Result response) {
        if (ticket != epoch || destroyed || work != Work.CLOUD) return;
        cloudCall = null;
        clearCloudTimeout();
        work = Work.IDLE;
        if (!canUseScreen() || getCurrentAccount() != account || getUserConfig().getClientUserId() != userId) {
            synchronizeCloudIdentity();
            clearComposer();
            setGenerationStatus(0);
        } else if (response.status() == 200) {
            if (wizard) {
                pendingSetting = AssistantSettingsProposal.parse(response.reply());
                if (pendingSetting == null) {
                    setGenerationStatus(R.string.LumaCloudAssistantNoSetting);
                } else {
                    prompt.setText("");
                    hasAnswer = true;
                    result.setText(getString(AssistantSettingsBridge.labelResId(pendingSetting.setting())));
                    setGenerationStatus(R.string.LumaCloudAssistantSuggestionReady);
                }
            } else if (conversations.addTurn(chatId, text, response.reply())) {
                prompt.setText("");
                renderCloudTranscript();
                setGenerationStatus(R.string.LumaCloudAssistantDone);
                revealCloudAnswer();
            } else {
                setGenerationStatus(R.string.LumaCloudAssistantEmpty);
            }
        } else {
            if (response.error() != null && !response.error().isEmpty()) {
                // Plain text only; never render server messages as HTML, links, or logs.
                generationStatus.setText(response.error());
                generationStatus.setVisibility(View.VISIBLE);
            } else {
                setGenerationStatus(switch (response.status()) {
                    case 429 -> R.string.LumaCloudAssistantLimit;
                    case WorkerAssistantClient.TIMEOUT -> R.string.LumaCloudAssistantTimeout;
                    case WorkerAssistantClient.NETWORK_ERROR -> R.string.LumaCloudAssistantNetwork;
                    case WorkerAssistantClient.INVALID_RESPONSE -> R.string.LumaCloudAssistantEmpty;
                    case WorkerAssistantClient.CANCELED -> R.string.LumaLocalAssistantStopped;
                    default -> R.string.LumaCloudAssistantFailed;
                });
            }
        }
        render();
    }

    private void confirmApplySetting() {
        if (!canUseScreen() || work != Work.IDLE || !settingsMode) return;
        synchronizeCloudIdentity();
        AssistantSettingsProposal.Proposal proposal = pendingSetting;
        if (proposal == null) return;
        long userId = historyUserId;
        long ticket = epoch;
        boolean current = AssistantSettingsBridge.current(proposal.setting());
        String label = getString(AssistantSettingsBridge.labelResId(proposal.setting()));
        String previousValue = getString(current ? R.string.LumaCloudAssistantSettingOn : R.string.LumaCloudAssistantSettingOff);
        String requestedValue = getString(proposal.enabled() ? R.string.LumaCloudAssistantSettingOn : R.string.LumaCloudAssistantSettingOff);
        showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                .setTitle(getString(R.string.LumaCloudAssistantReviewSetting))
                .setMessage(LocaleController.formatString(R.string.LumaCloudAssistantSettingPreview, label, previousValue, requestedValue))
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.LumaCloudAssistantApplySetting), (dialog, which) -> {
                    if (!canUseScreen() || work != Work.IDLE || !settingsMode || ticket != epoch
                            || pendingSetting != proposal || getUserConfig().getClientUserId() != userId) return;
                    pendingSetting = null;
                    hasAnswer = false;
                    result.setText("");
                    setGenerationStatus(AssistantSettingsBridge.apply(proposal, current)
                            ? (current == proposal.enabled() ? R.string.LumaCloudAssistantSettingUnchanged
                                    : R.string.LumaCloudAssistantSettingApplied)
                            : R.string.LumaCloudAssistantSettingStale);
                    render();
                }).create());
    }

    private void clearCloudTimeout() {
        if (cloudTimeout != null) {
            ui.removeCallbacks(cloudTimeout);
            cloudTimeout = null;
        }
    }

    private void cancelCloud() {
        clearCloudTimeout();
        if (cloudCall != null) {
            cloudCall.cancel();
            cloudCall = null;
        }
    }

    private void generateAnswer() {
        if (!canUseScreen() || work != Work.IDLE || !supported) return;
        final ModelSpec spec = modelStore.installedCandidate();
        if (spec == null) return;
        final String text = prompt.getText().toString().trim();
        if (text.isEmpty()) {
            setGenerationStatus(R.string.LumaLocalAssistantEnterPrompt);
            return;
        }
        final long ticket = ++epoch;
        work = Work.GENERATE;
        hasAnswer = false;
        result.setText("");
        setGenerationStatus(R.string.LumaLocalAssistantWorking);
        AndroidUtilities.hideKeyboard(prompt);
        render();
        try {
            if (engine == null) engine = new LocalTextEngine(getParentActivity().getApplicationContext());
            LocalTextEngine.Task task = engine.generate(spec, text, new LocalTextEngine.Listener() {
                @Override public void onResult(String text) {
                    if (ticket != epoch || destroyed || work != Work.GENERATE) return;
                    hasAnswer = true;
                    result.setText(text);
                    finishWork(ticket, R.string.LumaLocalAssistantDone);
                }

                @Override public void onError(LocalTextEngine.Reason reason) {
                    finishWork(ticket, inferenceError(reason));
                }
            });
            if (ticket == epoch && work == Work.GENERATE) inference = task;
        } catch (LinkageError error) {
            finishWork(ticket, inferenceError(LocalTextEngine.Reason.RUNTIME_LINK));
        } catch (OutOfMemoryError error) {
            finishWork(ticket, inferenceError(LocalTextEngine.Reason.AVAILABLE_MEMORY));
        } catch (RuntimeException error) {
            finishWork(ticket, inferenceError(LocalTextEngine.Reason.MODEL_ACCESS));
        }
    }

    private static int inferenceError(LocalTextEngine.Reason reason) {
        return switch (reason) {
            case ANDROID_VERSION -> R.string.LumaLocalAssistantNeedAndroid;
            case APP_ABI -> R.string.LumaLocalAssistantNeedArm64;
            case TOTAL_MEMORY -> R.string.LumaLocalAssistantNeedRam;
            case MEMORY_INFO -> R.string.LumaLocalAssistantMemoryUnknown;
            case AVAILABLE_MEMORY -> R.string.LumaLocalAssistantLowMemory;
            case MODEL_ACCESS -> R.string.LumaLocalAssistantModelAccess;
            case MISSING_MODEL -> R.string.LumaLocalAssistantBadModel;
            case INVALID_PROMPT -> R.string.LumaLocalAssistantShorten;
            case BUSY -> R.string.LumaLocalAssistantBusy;
            case TIMEOUT -> R.string.LumaLocalAssistantTimeout;
            case RUNTIME_LINK -> R.string.LumaLocalAssistantLink;
            case NATIVE_ENGINE -> R.string.LumaLocalAssistantNativeEngine;
            case NATIVE_SESSION -> R.string.LumaLocalAssistantNativeSession;
            case TOKENIZER -> R.string.LumaLocalAssistantTokenizer;
            case PREDICTION -> R.string.LumaLocalAssistantPrediction;
            case EMPTY_RESULT -> R.string.LumaLocalAssistantFailed;
            case RUNTIME_CLEANUP -> R.string.LumaLocalAssistantCleanup;
        };
    }

    private void stopCurrent() {
        if (work == Work.CLOUD) {
            ++epoch;
            cancelCloud();
            work = Work.IDLE;
            result.setText(getString(R.string.LumaLocalAssistantResultEmpty));
            setGenerationStatus(R.string.LumaLocalAssistantStopped);
            render();
        } else if (work == Work.DOWNLOAD && cancellation != null) {
            if (cancellation.cancel()) {
                setStatus(R.string.LumaLocalAssistantStopping);
            } else if (cancellation.isCommitting()) {
                setStatus(R.string.LumaLocalAssistantFinalizing);
            }
            downloadStop.setEnabled(false);
        } else if (work == Work.GENERATE) {
            if (inference != null) inference.cancel();
            inference = null;
            ++epoch;
            work = Work.IDLE;
            setGenerationStatus(R.string.LumaLocalAssistantStopped);
            result.setText(getString(R.string.LumaLocalAssistantResultEmpty));
            render();
        }
    }

    private void finishWork(long ticket, int message) {
        if (ticket != epoch || destroyed) return;
        inference = null;
        cancellation = null;
        Work finished = work;
        work = Work.IDLE;
        if (finished == Work.GENERATE) {
            setGenerationStatus(message);
            if (!hasAnswer) result.setText(getString(R.string.LumaLocalAssistantResultEmpty));
        } else {
            setStatus(message);
        }
        render();
    }

    private void clearComposer() {
        pendingSetting = null;
        hasAnswer = false;
        if (prompt != null) prompt.setText("");
        if (result != null) result.setText(getString(R.string.LumaLocalAssistantResultEmpty));
        refreshEntryControls();
    }

    @Override public void onResume() {
        super.onResume();
        if (cloud) {
            synchronizeCloudIdentity();
            renderCloudTranscript();
            render();
        } else if (work == Work.IDLE && status != null) {
            setInitialStatus();
            render();
        }
    }

    @Override public void onPause() {
        // Leaving the standalone tool never schedules a retry or preserves prompt text.
        cancelCloud();
        if (cancellation != null) cancellation.cancel();
        if (inference != null) inference.cancel();
        inference = null;
        cancellation = null;
        ++epoch;
        work = Work.IDLE;
        if (cloud) conversations.clearDrafts();
        clearComposer();
        setGenerationStatus(0);
        super.onPause();
    }

    @Override public void onFragmentDestroy() {
        destroyed = true;
        ++epoch;
        cancelCloud();
        if (cloudWorker != null) cloudWorker.shutdownNow();
        if (cancellation != null) cancellation.cancel();
        if (inference != null) inference.cancel();
        if (engine != null) engine.close();
        fileWorker.shutdownNow();
        palettePainters.clear();
        transcriptPalettePainters.clear();
        conversations.reset();
        if (transcript != null) transcript.removeAllViews();
        clearComposer();
        super.onFragmentDestroy();
    }
}
