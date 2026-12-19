"""Regression cases for the bottom dock. Run with Python 3 and a Java 17+ source launcher."""
from pathlib import Path
import subprocess
import tempfile
import unittest


ROOT = Path(__file__).resolve().parents[2] / "TMessagesProj/src"
UI = ROOT / "main/java/org/telegram/ui"
MOD = ROOT / "mod/java/org/telegram"


def method(path, declaration):
    source = path.read_text()
    start = source.index("    " + declaration)
    return source[start:source.index("\n    }", start) + len("\n    }")]


class DockNavigationTest(unittest.TestCase):
    def run_java(self, methods, fixtures):
        with tempfile.TemporaryDirectory() as work:
            runner = Path(work) / "Check.java"
            runner.write_text(fixtures.replace("/* production */", "\n".join(methods)))
            result = subprocess.run(["java", str(runner)], text=True, capture_output=True)
            self.assertEqual(result.returncode, 0, result.stderr)

    def test_tab_order_matches_visible_destinations_and_reverses_for_rtl(self):
        refresh = method(UI / "MainTabsLayout.java", "public void refreshPrimaryNavigation(")
        self.run_java([refresh], """
class Check {
    static class android {static class os {static class Build {static class VERSION {static int SDK_INT=30;}}}}
    static class LocaleController {static boolean isRTL;}
    static class View {
        static final int NO_ID=-1;static int seq;static int generateViewId(){return ++seq;}
        int id=NO_ID,after=NO_ID,next=NO_ID,important,column=-1;boolean focus,visible=true;
        int getId(){return id;}void setId(int i){id=i;}void setFocusable(boolean b){focus=b;}
        void setImportantForAccessibility(int i){important=i;} void setNextFocusForwardId(int i){next=i;}
        void setAccessibilityTraversalAfter(int i){after=i;}
    }
    static class GlassTabView extends View {void setNavigationColumn(int c,boolean config){column=c;}}
    static final int IMPORTANT_FOR_ACCESSIBILITY_YES=1,IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS=4;
    boolean primaryNavigationDock=true;int navigationColumns,layouts;
    GlassTabView[] tabs={new GlassTabView(),new GlassTabView(),new GlassTabView(),new GlassTabView()};
    void requestLayout(){layouts++;}int getChildCount(){return tabs.length;} View getChildAt(int i){return tabs[i];}
    boolean isViewVisible(View v){return v.visible;}
    /* production */
    void verify(int... order){
        if(navigationColumns!=order.length)throw new AssertionError("count");
        for(int p=0;p<order.length;p++){var v=tabs[order[p]];
            if(v.column!=p||!v.focus||v.important!=1||v.after!=(p==0?-1:tabs[order[p-1]].id)
                    ||v.next!=(p==order.length-1?-1:tabs[order[p+1]].id))throw new AssertionError("slot "+p);
        }
        for(var t:tabs)if(!t.visible&&(t.focus||t.important!=4||t.column!=-1||t.after!=-1||t.next!=-1))
            throw new AssertionError("outgoing tab remained reachable");
    }
    public static void main(String[] args){var s=new Check();
        s.tabs[1].visible=false;s.refreshPrimaryNavigation(false);s.verify(0,2,3);
        s.tabs[1].visible=true;s.tabs[2].visible=false;s.refreshPrimaryNavigation(false);s.verify(0,1,3);
        LocaleController.isRTL=true;s.refreshPrimaryNavigation(true);s.verify(3,1,0);
        if(s.layouts!=1)throw new AssertionError("font/locale relayout");
    }
}""")

    def test_inset_gutters_do_not_capture_chat_taps_or_steal_an_existing_drag(self):
        dispatch = method(MOD / "ui/Components/glass/DockGestureLayout.java", "public boolean dispatchTouchEvent(")
        self.run_java([dispatch], """
class Check extends Parent {
    static final int VISIBLE=0;
    boolean enabled=true;View tab=new View();
    static class View{
        boolean enabled=true;int visibility=0;
        float getX(){return 55;}float getY(){return 3;}int getWidth(){return 140;}int getHeight(){return 52;}
        int getVisibility(){return visibility;}boolean isEnabled(){return enabled;}
    }
    boolean isEnabled(){return enabled;}int getChildCount(){return 1;}View getChildAt(int i){return tab;}
    /* production */
    void check(int a,int x,int y,boolean expected){
        if(dispatchTouchEvent(new MotionEvent(a,x,y))!=expected)throw new AssertionError("touch "+x+","+y);
    }
    public static void main(String[] args){var s=new Check();
        s.check(0,55,3,true);s.check(0,194,54,true);s.check(0,54,30,false);s.check(0,195,30,false);
        s.check(0,65,2,false);s.check(0,65,55,false);s.check(2,65,72,true);
        s.tab.visibility=8;s.check(0,80,40,false);s.tab.visibility=0;s.tab.enabled=false;s.check(0,80,40,false);
    }
}
class Parent {public boolean dispatchTouchEvent(MotionEvent e){return true;}}
record MotionEvent(int getActionMasked,float getX,float getY){static final int ACTION_DOWN=0;}
""")

    def test_text_allowance_does_not_change_icons_only_or_basic_dock(self):
        height = method(MOD / "messenger/forkgram/ModTabs.java", "public static int heightDp(")
        self.run_java([height], """
class Check {
    static class CustomUiConfig {static final int DOCK_LABELS_ICONS_ONLY=2;static int mode;static boolean custom=true;
        static boolean isCustomMode(){return custom;}static int getDockHeightDp(){return 48;}static int getDockLabelMode(){return mode;}}
    static class DialogsActivity{static int MAIN_TABS_HEIGHT=51;}
    static class Store {float fontScale=1;Store getResources(){return this;}Store getConfiguration(){return this;}}
    static class ApplicationLoader{static Store applicationContext=new Store();}
    /* production */
    static void expect(int h){if(heightDp()!=h)throw new AssertionError("height="+heightDp());}
    public static void main(String[] a){
        expect(48);ApplicationLoader.applicationContext.fontScale=2;expect(64);
        CustomUiConfig.mode=2;expect(48);CustomUiConfig.mode=1;CustomUiConfig.custom=false;expect(51);
        CustomUiConfig.custom=true;ApplicationLoader.applicationContext=null;expect(48);
    }
}""")


if __name__ == "__main__":
    unittest.main()
