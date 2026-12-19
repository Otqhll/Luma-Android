"""Reproduce the queued software frame path of a procedural wallpaper material switch."""
import re
import subprocess
import tempfile
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[2] / "TMessagesProj/src"
SOURCE = ROOT / "mod/java/org/telegram/ui/Components/LiveWallpaperBlur.java"


class LiveWallpaperMaterialTest(unittest.TestCase):
    def test_normal_never_displays_an_old_liquid_frame_while_async_worker_finishes(self):
        src = SOURCE.read_text(encoding="utf-8").split("class Software implements Runnable", 1)[1]
        methods = []
        for pattern in (r"        void draw\(Canvas canvas,", r"        private void publish\("):
            found = re.search(pattern + r".*?\n        \}", src, re.S)
            self.assertIsNotNone(found, pattern)
            methods.append(found.group())
        fixtures = """
class Check {
    record Bitmap(int marker) {}
    static final class Bounds {void set(int a,int b,int c,int d){}}
    static final class Canvas {
        int pixel;
        void drawColor(int c){pixel=c;}
        void drawBitmap(Bitmap b,Object ignored,Bounds bounds,Object paint){pixel=b.marker();}
    }
    static final class WallpaperBlurGeometry {
        final int width,height,style;
        WallpaperBlurGeometry(int w,int h,int s){width=w;height=h;style=s;}
    }
    static final class LiveWallpaperScene {int source;boolean zoom;}
    static final class LiveWallpaperRenderer {
        void snapshot(LiveWallpaperScene x,int source,boolean zoom){x.source=source;x.zoom=zoom;}
    }
    static final class Queue {int calls;void postRunnable(Object v){calls++;}}
    static final class SystemClock {static long uptimeMillis(){return 100;}}
    final LiveWallpaperScene scene=new LiveWallpaperScene();
    final Queue queue=new Queue(); final Bounds bounds=new Bounds(); final Object paint=new Object();
    Bitmap front,back;
    WallpaperBlurGeometry requested,rendering;
    int source; boolean zoom,inFlight,refresh,released;
    long lastRequest;
    Runnable onReady;
    int callbacks;
    static final int OLD=0xff754f95, NEW=0xff364662, NEUTRAL=0xff060914;
"""
        scenarios = """
    void check(){
        var output=new Canvas();var renderer=new LiveWallpaperRenderer();
        var liquid=new WallpaperBlurGeometry(280,480,5);
        var normal=new WallpaperBlurGeometry(280,480,0);
        var sameMaterialResized=new WallpaperBlurGeometry(300,520,0);
        source=14;requested=rendering=liquid;inFlight=true;scene.source=14;
        front=new Bitmap(OLD);
        draw(output,280,480,liquid,renderer,14,false,false,()->callbacks++);
        expect(output.pixel==OLD,"unchanged panel should reuse its current buffer");
        draw(output,280,480,normal,renderer,14,false,false,()->callbacks++);
        expect(output.pixel==NEUTRAL,"Normal painted a stale refracted Liquid frame");
        back=new Bitmap(OLD); publish();
        expect(front==null && callbacks==1,"old async frame became visible after material change");
        draw(output,280,480,normal,renderer,14,false,false,()->callbacks++);
        expect(queue.calls==1 && rendering==normal,"the new frame did not get requested");
        back=new Bitmap(NEW);publish();draw(output,280,480,normal,renderer,14,false,false,()->callbacks++);
        expect(output.pixel==NEW,"the renderer did not recover from the transition");
        draw(output,300,520,sameMaterialResized,renderer,14,false,false,()->callbacks++);
        expect(output.pixel==NEW,"compatible frame reuse should survive a same-material portrait resize");
    }
    static void expect(boolean b,String why){if(!b)throw new AssertionError(why);}
    public static void main(String[] args){new Check().check();}
}
"""
        with tempfile.TemporaryDirectory() as work:
            fn = Path(work) / "Check.java"
            fn.write_text(fixtures + "\n".join(methods) + scenarios, encoding="utf-8")
            result = subprocess.run(["java", str(fn)], text=True, capture_output=True, check=False)
            self.assertEqual(0, result.returncode, result.stderr)
