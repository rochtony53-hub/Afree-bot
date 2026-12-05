package mg.afreebot;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Bitmap;
import android.hardware.HardwareBuffer;
import android.view.Display;

/**
 * Lecture d'une toute petite zone de l'ecran (capture d'ecran Android 11+) pour savoir
 * si le coeur du bouton j'aime est orange (deja aime). Rien n'est enregistre ni envoye :
 * seule la part de pixels orange est calculee, puis la capture est liberee.
 */
final class ScreenProbe {

    interface Callback {
        /**
         * center = part d'orange (0..1) dans le disque du coeur, ou -1 si la capture est illisible ;
         * ring = part d'orange dans l'anneau autour du bouton (fond de la video), ou -1.
         */
        void done(float center, float ring);
    }

    interface BlobCallback {
        /** count = pixels orange (0 = aucun bouton orange, -1 = capture illisible) ; (cx, cy) = centre, ecran. */
        void done(int count, int cx, int cy);
    }

    private ScreenProbe() {}

    /** Cherche un bouton orange (ex. "envoyer") dans le rectangle (x0,y0)-(x1,y1) : capture Android 11+. */
    static void orangeBlobIn(final AccessibilityService svc, final int x0, final int y0, final int x1,
                             final int y1, final int minCount, final BlobCallback cb) {
        svc.takeScreenshot(Display.DEFAULT_DISPLAY, svc.getMainExecutor(),
                new AccessibilityService.TakeScreenshotCallback() {
                    @Override
                    public void onSuccess(AccessibilityService.ScreenshotResult result) {
                        int count = -1, cx = -1, cy = -1;
                        HardwareBuffer hb = null;
                        try {
                            hb = result.getHardwareBuffer();
                            Bitmap hw = Bitmap.wrapHardwareBuffer(hb, result.getColorSpace());
                            if (hw != null) {
                                Bitmap sw = hw.copy(Bitmap.Config.ARGB_8888, false);
                                hw.recycle();
                                if (sw != null) {
                                    int ax = Math.max(0, x0);
                                    int ay = Math.max(0, y0);
                                    int bx = Math.min(sw.getWidth(), x1);
                                    int by = Math.min(sw.getHeight(), y1);
                                    int w = bx - ax;
                                    int h = by - ay;
                                    if (w > 0 && h > 0) {
                                        int[] px = new int[w * h];
                                        sw.getPixels(px, 0, w, ax, ay, w, h);
                                        int[] r = TextRules.orangeBlob(px, w, h, ax, ay, minCount);
                                        count = r[0];
                                        cx = r[1];
                                        cy = r[2];
                                    }
                                    sw.recycle();
                                }
                            }
                        } catch (Throwable ignored) {
                            count = -1;
                        } finally {
                            try {
                                if (hb != null) hb.close();
                            } catch (Throwable ignored) { }
                        }
                        cb.done(count, cx, cy);
                    }

                    @Override
                    public void onFailure(int errorCode) {
                        cb.done(-1, -1, -1);
                    }
                });
    }

    static void orangeRatioAt(final AccessibilityService svc, final int cx, final int cy,
                              final int rad, final Callback cb) {
        svc.takeScreenshot(Display.DEFAULT_DISPLAY, svc.getMainExecutor(),
                new AccessibilityService.TakeScreenshotCallback() {
                    @Override
                    public void onSuccess(AccessibilityService.ScreenshotResult result) {
                        float ratio = -1f;
                        float ring = -1f;
                        HardwareBuffer hb = null;
                        try {
                            hb = result.getHardwareBuffer();
                            Bitmap hw = Bitmap.wrapHardwareBuffer(hb, result.getColorSpace());
                            if (hw != null) {
                                Bitmap sw = hw.copy(Bitmap.Config.ARGB_8888, false);
                                hw.recycle();
                                if (sw != null) {
                                    int rad2 = rad * 2;
                                    int x0 = Math.max(0, cx - rad2);
                                    int y0 = Math.max(0, cy - rad2);
                                    int x1 = Math.min(sw.getWidth(), cx + rad2 + 1);
                                    int y1 = Math.min(sw.getHeight(), cy + rad2 + 1);
                                    int w = x1 - x0;
                                    int h = y1 - y0;
                                    if (w > 0 && h > 0) {
                                        int[] px = new int[w * h];
                                        sw.getPixels(px, 0, w, x0, y0, w, h);
                                        ratio = TextRules.orangeRatio(px, w, h, x0, y0, cx, cy, rad);
                                        ring = TextRules.orangeRingRatio(px, w, h, x0, y0, cx, cy,
                                                Math.round(rad * 1.5f), rad2);
                                    }
                                    sw.recycle();
                                }
                            }
                        } catch (Throwable ignored) {
                            ratio = -1f;
                            ring = -1f;
                        } finally {
                            try {
                                if (hb != null) hb.close();
                            } catch (Throwable ignored) { }
                        }
                        cb.done(ratio, ring);
                    }

                    @Override
                    public void onFailure(int errorCode) {
                        cb.done(-1f, -1f);
                    }
                });
    }
}
