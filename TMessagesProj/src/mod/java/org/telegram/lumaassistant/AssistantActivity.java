package org.telegram.lumaassistant;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.InputFilter;
import android.text.InputType;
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

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BackDrawable;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/** Standalone, foreground-only local prompt screen; no chat context, state saving, or send actions. */
public final class AssistantActivity extends BaseFragment {
    private enum Work { IDLE, DOWNLOAD, DELETE, GENERATE }

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService fileWorker = Executors.newSingleThreadExecutor();
    private ModelStore modelStore;
    private LocalTextEngine engine;
    private LocalTextEngine.Task inference;
    private AtomicBoolean cancellation;
    private Work work = Work.IDLE;
    private long epoch;
    private boolean destroyed;
    private boolean supported;

    private Button download;
    private Button remove;
    private Button generate;
    private Button stop;
    private Button clear;
    private EditText prompt;
    private TextView status;
    private TextView result;
    private ProgressBar progress;

    @Override public View createView(Context context) {
        final Context app = context.getApplicationContext();
        modelStore = new ModelStore(app.getNoBackupFilesDir());
        supported = LocalTextEngine.isSupportedDevice(app);

        actionBar.setTitle(getString(R.string.LumaLocalAssistantTitle));
        actionBar.setBackButtonDrawable(new BackDrawable(false));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) {
                if (id == -1) finishFragment();
            }
        });

        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        scroll.setSaveEnabled(false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // Do not feed Android's content capture service any prompt or result view state.
            scroll.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS);
        }
        scroll.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundWhite));
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(14), dp(20), dp(24));
        content.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        scroll.addView(content, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        add(content, heading(context, R.string.LumaLocalAssistantTitle), 0);
        add(content, paragraph(context, R.string.LumaLocalAssistantPrivacy), 6);
        add(content, paragraph(context, R.string.LumaLocalAssistantHardware), 10);

        add(content, heading(context, R.string.LumaLocalAssistantModelTitle), 18);
        add(content, paragraph(context, R.string.LumaLocalAssistantSource), 6);
        download = action(context, R.string.LumaLocalAssistantDownload, this::downloadModel);
        remove = action(context, R.string.LumaLocalAssistantDelete, this::confirmDeleteModel);
        add(content, download, 8);
        add(content, remove, 3);

        progress = new ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setContentDescription(getString(R.string.LumaLocalAssistantDownloadProgress));
        int accent = getThemedColor(Theme.key_windowBackgroundWhiteBlueText);
        progress.setProgressTintList(ColorStateList.valueOf(accent));
        progress.setIndeterminateTintList(ColorStateList.valueOf(accent));
        add(content, progress, 3);
        status = paragraph(context, 0);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(content, status, 5);

        add(content, heading(context, R.string.LumaLocalAssistantPromptTitle), 16);
        prompt = new EditText(context) {
            @Override public boolean onTextContextMenuItem(int id) {
                if (id == android.R.id.paste || id == android.R.id.pasteAsPlainText) return false;
                return super.onTextContextMenuItem(id);
            }

            @Override public boolean onDragEvent(DragEvent event) {
                return false;
            }
        };
        prompt.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
        prompt.setHintTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText2));
        prompt.setHint(getString(R.string.LumaLocalAssistantPromptHint));
        prompt.setTextSize(16);
        prompt.setMinLines(3);
        prompt.setMaxLines(8);
        prompt.setGravity(Gravity.TOP | Gravity.START);
        prompt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        prompt.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        prompt.setFilters(new InputFilter[] { new InputFilter.LengthFilter(LocalTextEngine.MAX_PROMPT_CHARS) });
        prompt.setSaveEnabled(false);
        prompt.setFreezesText(false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            prompt.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
            prompt.setTextClassifier(TextClassifier.NO_OP);
        }
        prompt.setBackgroundTintList(ColorStateList.valueOf(accent));
        add(content, prompt, 3);

        generate = action(context, R.string.LumaLocalAssistantGenerate, this::generateAnswer);
        stop = action(context, R.string.LumaLocalAssistantStop, this::stopCurrent);
        clear = action(context, R.string.LumaLocalAssistantClear, this::clearText);
        add(content, generate, 8);
        add(content, stop, 3);
        add(content, clear, 3);

        add(content, heading(context, R.string.LumaLocalAssistantResultTitle), 16);
        result = paragraph(context, 0);
        result.setTextSize(16);
        result.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
        result.setSaveEnabled(false);
        add(content, result, 5);
        clearText();
        setInitialStatus();
        render();
        return fragmentView = scroll;
    }

    private TextView heading(Context context, int label) {
        TextView view = new TextView(context);
        view.setTextSize(16);
        view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        view.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
        view.setText(getString(label));
        return view;
    }

    private TextView paragraph(Context context, int label) {
        TextView view = new TextView(context);
        view.setTextSize(14);
        view.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText2));
        if (label != 0) view.setText(getString(label));
        return view;
    }

    private Button action(Context context, int label, Runnable callback) {
        Button button = new Button(context);
        button.setAllCaps(false);
        button.setText(getString(label));
        button.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
        button.setMinHeight(dp(48));
        button.setBackground(Theme.createSimpleSelectorRoundRectDrawable(
                dp(12), getThemedColor(Theme.key_windowBackgroundGray), getThemedColor(Theme.key_listSelector)));
        button.setOnClickListener(v -> callback.run());
        return button;
    }

    private static void add(LinearLayout parent, View child, int marginTop) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(marginTop);
        parent.addView(child, params);
    }

    private void setInitialStatus() {
        if (!supported) setStatus(R.string.LumaLocalAssistantUnsupported);
        else if (modelStore.hasModel()) setStatus(R.string.LumaLocalAssistantModelReady);
        else if (modelStore.hasModelFile()) setStatus(R.string.LumaLocalAssistantBadModel);
        else setStatus(R.string.LumaLocalAssistantNoModel);
    }

    private void setStatus(int resource) {
        if (status != null) status.setText(getString(resource));
    }

    private void render() {
        if (status == null) return;
        final boolean idle = work == Work.IDLE;
        final boolean haveModel = modelStore.hasModel();
        remove.setVisibility(modelStore.hasModelFile() ? View.VISIBLE : View.GONE);
        remove.setEnabled(idle);
        download.setVisibility(supported && !haveModel ? View.VISIBLE : View.GONE);
        download.setEnabled(idle);
        generate.setEnabled(idle && supported && haveModel);
        prompt.setEnabled(supported && idle);
        stop.setVisibility(work == Work.DOWNLOAD || work == Work.GENERATE ? View.VISIBLE : View.GONE);
        stop.setEnabled(true);
        clear.setEnabled(idle);
        progress.setVisibility(work == Work.DOWNLOAD || work == Work.GENERATE ? View.VISIBLE : View.GONE);
        progress.setIndeterminate(work == Work.GENERATE);
    }

    private boolean canUseScreen() {
        return !destroyed && !isPaused && getParentActivity() != null && isLastFragment();
    }

    private void downloadModel() {
        if (!canUseScreen() || !supported || work != Work.IDLE || modelStore.hasModel()) return;
        final AtomicBoolean token = new AtomicBoolean();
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
                store.download(token::get, percent -> ui.post(() -> {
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
        };
    }

    private void confirmDeleteModel() {
        if (!canUseScreen() || work != Work.IDLE || !modelStore.hasModelFile()) return;
        showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                .setTitle(getString(R.string.LumaLocalAssistantDelete))
                .setMessage(getString(R.string.LumaLocalAssistantDeleteConfirm))
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.Delete), (dialog, which) -> deleteModel())
                .create());
    }

    private void deleteModel() {
        if (!canUseScreen() || work != Work.IDLE) return;
        final long ticket = ++epoch;
        final ModelStore store = modelStore;
        work = Work.DELETE;
        render();
        fileWorker.execute(() -> {
            int outcome = R.string.LumaLocalAssistantNoModel;
            try {
                store.delete();
            } catch (ModelStore.Failure error) {
                outcome = downloadError(error.problem);
            } catch (IOException | RuntimeException error) {
                outcome = R.string.LumaLocalAssistantStorage;
            }
            final int message = outcome;
            ui.post(() -> finishWork(ticket, message));
        });
    }

    private void generateAnswer() {
        if (!canUseScreen() || work != Work.IDLE || !supported || !modelStore.hasModel()) return;
        final String text = prompt.getText().toString().trim();
        if (text.isEmpty()) {
            setStatus(R.string.LumaLocalAssistantEnterPrompt);
            return;
        }
        final long ticket = ++epoch;
        work = Work.GENERATE;
        result.setText("");
        setStatus(R.string.LumaLocalAssistantWorking);
        render();
        try {
            if (engine == null) engine = new LocalTextEngine(getParentActivity().getApplicationContext());
            LocalTextEngine.Task task = engine.generate(modelStore.modelFile(), text, new LocalTextEngine.Listener() {
                @Override public void onResult(String text) {
                    if (ticket != epoch || destroyed || work != Work.GENERATE) return;
                    result.setText(text);
                    finishWork(ticket, R.string.LumaLocalAssistantDone);
                }

                @Override public void onError(LocalTextEngine.Reason reason) {
                    finishWork(ticket, switch (reason) {
                        case UNSUPPORTED_DEVICE -> R.string.LumaLocalAssistantLowMemory;
                        case MISSING_MODEL -> R.string.LumaLocalAssistantBadModel;
                        case INVALID_PROMPT -> R.string.LumaLocalAssistantShorten;
                        case BUSY -> R.string.LumaLocalAssistantBusy;
                        case TIMEOUT -> R.string.LumaLocalAssistantTimeout;
                        case INFERENCE_FAILED -> R.string.LumaLocalAssistantFailed;
                    });
                }
            });
            if (ticket == epoch && work == Work.GENERATE) inference = task;
        } catch (RuntimeException | LinkageError error) {
            finishWork(ticket, R.string.LumaLocalAssistantFailed);
        }
    }

    private void stopCurrent() {
        if (work == Work.DOWNLOAD && cancellation != null) {
            cancellation.set(true);
            setStatus(R.string.LumaLocalAssistantStopping);
            stop.setEnabled(false);
        } else if (work == Work.GENERATE) {
            if (inference != null) inference.cancel();
            inference = null;
            ++epoch;
            work = Work.IDLE;
            setStatus(R.string.LumaLocalAssistantStopped);
            render();
        }
    }

    private void finishWork(long ticket, int message) {
        if (ticket != epoch || destroyed) return;
        inference = null;
        cancellation = null;
        work = Work.IDLE;
        setStatus(message);
        render();
    }

    private void clearText() {
        if (prompt != null) prompt.setText("");
        if (result != null) result.setText(getString(R.string.LumaLocalAssistantResultEmpty));
    }

    @Override public void onResume() {
        super.onResume();
        if (work == Work.IDLE && status != null) {
            setInitialStatus();
            render();
        }
    }

    @Override public void onPause() {
        // Leaving the standalone tool never schedules a download restart or preserves prompt text.
        if (cancellation != null) cancellation.set(true);
        if (inference != null) inference.cancel();
        inference = null;
        cancellation = null;
        ++epoch;
        work = Work.IDLE;
        clearText();
        super.onPause();
    }

    @Override public void onFragmentDestroy() {
        destroyed = true;
        ++epoch;
        if (cancellation != null) cancellation.set(true);
        if (inference != null) inference.cancel();
        if (engine != null) engine.close();
        fileWorker.shutdownNow();
        clearText();
        super.onFragmentDestroy();
    }
}
