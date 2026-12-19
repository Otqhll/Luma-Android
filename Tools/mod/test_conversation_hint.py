"""Regressions for the conversation composer: retain hint content and invalidate only old wallpaper material."""
import re
import subprocess
import tempfile
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[2] / "TMessagesProj/src"
COMPONENTS = ROOT / "main/java/org/telegram/ui/Components"
MOD = ROOT / "mod/java/org/telegram/lumastyle"


def methods(source, names):
    return "\n".join(
        text
        for name in names
        for text in re.findall(rf"    [^\n]*?\b{name}\([^\n]*\) \{{.*?\n    \}}", source, re.S)
    )


def run_java(source):
    with tempfile.TemporaryDirectory() as work:
        entry = Path(work) / "Check.java"
        entry.write_text(source, encoding="utf-8")
        return subprocess.run(["java", str(entry)], text=True, capture_output=True)


class ConversationHintTest(unittest.TestCase):
    def test_large_scale_and_resizing_keep_full_rtl_hint_without_mutating_the_draft(self):
        editable = (COMPONENTS / "EditTextBoldCursor.java").read_text(encoding="utf-8")
        island = (MOD / "ConversationIsland.java").read_text(encoding="utf-8")
        original = methods(editable, ("setHintText", "getHintLayoutEx", "refreshHintMetrics"))
        self.assertIn("getHintLayoutEx", original)
        apply = methods(island, ("draftTextSizeDp", "applyTypography"))
        self.assertIn("applyTypography", apply)
        program = """
class Check {
    static boolean custom;
    static final class CustomUiConfig { static final int COMPOSER_STANDARD=0; }
    static int style(){return custom?1:0;}
    static final class SharedConfig { static boolean fontSizeIsDefault=true;static int fontSize=26; }
    static final class LocaleController { static boolean isRTL=true; }
    static final class Build {
       static final class VERSION {static int SDK_INT=35;}
       static final class VERSION_CODES {static final int P=28,VANILLA_ICE_CREAM=35;}
    }
    static final class DisplayMetrics { float density=2,fontScale=1.5f; }
    static final class Resources { final DisplayMetrics metrics=new DisplayMetrics(); DisplayMetrics getDisplayMetrics(){return metrics;} }
    static final class TypedValue {
        static final int COMPLEX_UNIT_SP=2,COMPLEX_UNIT_DIP=1;
        static float applyDimension(int u,float value,DisplayMetrics m){return value*m.density*(u==2?m.fontScale:1);}
    }
    static final class TextPaint {float fontSize=36f;}
    static class Layout {
        enum Alignment { ALIGN_NORMAL }
        final CharSequence text;
        final TextPaint paint;
        final float bakedLineHeight;
        Layout(CharSequence t,TextPaint p){text=t;paint=p;bakedLineHeight=p.fontSize;}
        CharSequence getText(){return text;} TextPaint getPaint(){return paint;}
    }
    static class StaticLayout extends Layout {
        StaticLayout(CharSequence t, TextPaint p, int w, Alignment a,float b,float c, boolean d){super(t,p);}
    }
    static final class SubstringLayoutAnimator {
        SubstringLayoutAnimator(EditTextBoldCursor v){}
        void create(Layout l,CharSequence x,CharSequence y,TextPaint p){}
        void cancel(){}
    }
    static final class Animated {void setText(CharSequence text,boolean animate){}}
    static final class TextUtils {
       enum TruncateAt {END}
       static CharSequence ellipsize(CharSequence text,TextPaint p,float w, TruncateAt mode) {
           int slots=(int)(w/(p.fontSize*.5f));
           return slots >= text.length()?text:text.subSequence(0, Math.max(0,slots-1))+"…";
       }
       static boolean equals(CharSequence a, CharSequence b){return a.toString().contentEquals(b);}
    }
    static final class EditTextBoldCursor {
        StaticLayout hintLayout; CharSequence hint; Animated hintAnimatedDrawable;
        SubstringLayoutAnimator hintAnimator;
        final TextPaint paint=new TextPaint(); final Resources resources=new Resources();
        boolean rt, spacing, localeHeight; int width=108, relayout;
        final StringBuilder draft=new StringBuilder("سلام · Luma 🪻");
        final int selectionStart=1,selectionEnd=3,composingStart=0,composingEnd=4;
        void setSupportRtlHint(boolean b){rt=b;}
        boolean isFallbackLineSpacing(){return spacing;} void setFallbackLineSpacing(boolean b){spacing=b;}
        boolean isLocalePreferredLineHeightForMinimumUsed(){return localeHeight;}
        void setLocalePreferredLineHeightForMinimumUsed(boolean b){localeHeight=b;}
        float getTextSize(){return paint.fontSize;}
        void setTextSize(int unit,float size){paint.fontSize=TypedValue.applyDimension(unit,size,resources.metrics);}
        Resources getResources(){return resources;} TextPaint getPaint(){return paint;}
        int getMeasuredWidth(){return width;} int dp(int d){return d*2;}
        void invalidate(){} void requestLayout(){relayout++;}
        void resized(int newWidth){width=newWidth;setHintText(hint,false,paint);}
    """ + original + """
    }
    """ + apply + """
    static void expect(boolean v,String message){if(!v)throw new AssertionError(message);}
    public static void main(String[] args) {
        EditTextBoldCursor field=new EditTextBoldCursor();
        CharSequence complete="رد على الرسالة · Reply to this conversation";
        field.setHintText(complete);
        expect(!field.getHintLayoutEx().getText().equals(complete),"not a real ellipsis fixture");
        StringBuilder originalDraft=field.draft;
        custom=true; applyTypography(field,true);
        expect(field.rt && field.spacing && field.localeHeight,"RTL and mixed-script controls");
        expect(field.getTextSize()==54f,"system large font");
        field.resized(1600);
        expect(field.getHintLayoutEx().getText().equals(complete),
               "RTL placeholder stayed permanently shortened after font change and a wider viewport");
        expect(field.getHintLayoutEx().bakedLineHeight==54f,"scaled line metrics");
        custom=false; applyTypography(field,true);
        expect(!field.rt && !field.spacing && !field.localeHeight,"native settings restored");
        expect(field.getTextSize()==36f && field.getHintLayoutEx().bakedLineHeight==36f,
               "unchanged glyphs still need rebuilt line metrics");
        custom=true; SharedConfig.fontSizeIsDefault=false; applyTypography(field,true);
        expect(field.getTextSize()==52f,"explicit Telegram font size takes priority");
        expect(field.draft==originalDraft && field.selectionStart==1 && field.selectionEnd==3
               && field.composingStart==0 && field.composingEnd==4,"draft, selection or IME changed");
    }
}
"""
        result = run_java(program)
        self.assertEqual(0, result.returncode, result.stderr)

    def test_switching_to_normal_clears_old_motion_without_reloading_the_same_wallpaper(self):
        frame = (COMPONENTS / "SizeNotifierFrameLayout.java").read_text(encoding="utf-8")
        body = methods(frame, ("updateChatGlassStyle",))
        self.assertIn("updateChatGlassStyle", body)
        program = """
class Check {
    boolean chatGlassStyleEnabled=true, chatWallpaperStylingAllowed=true, protectedOrOwn;
    int syncedSource=7,wantedSource=7,wantedStyle=5, appliedWallpaperStyle=5;
    int cancels,viewBlur,configCalls,invalidates;
    static class MainScreenBackground {static final int STYLE_NORMAL=0;}
    class View {void invalidate(){invalidates++;}}
    class BackgroundView extends View {void syncVideo(){configCalls++;}}
    class Renderer {int resets,releases;boolean hasEffects=true;
        void pauseMotion(){resets++;hasEffects=false;}void releaseScene(){releases++;} }
    View backgroundView=new BackgroundView();Renderer chatLiveRenderer=new Renderer();
    int selectedWallpaper(){return protectedOrOwn?0:wantedSource;}
    int wallpaperStyle(){return chatWallpaperStylingAllowed?wantedStyle:0;}
    boolean mayStyleChatWallpaper(){return !protectedOrOwn;}
    void cancelChatWallpaperGesture(){cancels++;}
    int legacyBackgroundBlur(){return 0;}
    void updateBackgroundBlur(int v){viewBlur=v;}
    void checkLayerType(){} void checkMotion(){} void invalidate(){}
""" + body + """
    static void expect(boolean v,String msg){if(!v)throw new AssertionError(msg);}
    void verify(){
        updateChatGlassStyle();
        expect(chatLiveRenderer.hasEffects,"unchanged material interrupted a gesture");
        wantedStyle=0; updateChatGlassStyle();
        expect(!chatLiveRenderer.hasEffects && cancels==1,"Liquid ripple remains after selecting Normal");
        expect(chatLiveRenderer.releases==0 && viewBlur==0,"stable source reloaded or received a second blur");
        chatLiveRenderer.hasEffects=true; updateChatGlassStyle();
        expect(chatLiveRenderer.hasEffects && cancels==1,"a new Normal-only gesture was not honored");
        wantedSource=8; updateChatGlassStyle();
        expect(!chatLiveRenderer.hasEffects && chatLiveRenderer.releases==1,"source transition used stale scene");
        protectedOrOwn=true; updateChatGlassStyle();
        expect(syncedSource==0 && !chatWallpaperStylingAllowed,"native protected route not restored");
    }
    public static void main(String[] args){new Check().verify();}
}
"""
        result = run_java(program)
        self.assertEqual(0, result.returncode, result.stderr)
