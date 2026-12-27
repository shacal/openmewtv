package fi.rembo.openmewtv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.widget.ImageView;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import android.graphics.ImageDecoder;
import android.media.tv.TvContract;
import android.util.LruCache;
import java.io.IOException;

final class ChannelLogos {
    private static final LruCache<String, Bitmap> cache = new LruCache<String, Bitmap>(1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap value) {
            return value.getAllocationByteCount();
        }
    };

    // Sample the decoded artwork once on the loading thread. Weak keys follow the bitmap cache.
    private static final Map<Bitmap, Integer> lights = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Paint spotlight = new Paint(Paint.ANTI_ALIAS_FLAG);
    static {
        spotlight.setShader(new RadialGradient(0, 0, 1,
                new int[]{0xfff8faff, 0xfaf8faff, 0x86e1e6ff, 0x00d7defe},
                new float[]{0, .38f, .68f, 1}, Shader.TileMode.CLAMP));
    }

    // Only the UI thread draws. Reuse the gradient for every size and aspect ratio.
    static void light(Canvas canvas, Bitmap image, float cx, float cy, float rx, float ry) {
        Integer alpha = lights.get(image);
        if (alpha == null || alpha == 0) return;
        spotlight.setAlpha(alpha * 4 / 5);
        canvas.save();
        canvas.translate(cx, cy);
        canvas.scale(rx, ry);
        canvas.drawCircle(0, 0, 1, spotlight);
        canvas.restore();
    }

    static ImageView imageView(Context context) {
        return new ImageView(context) {
            private Bitmap image;

            @Override public void setImageBitmap(Bitmap bitmap) {
                image = bitmap;
                super.setImageBitmap(bitmap);
            }

            @Override protected void onDraw(Canvas canvas) {
                if (image != null && getDrawable() != null) {
                    float x = getWidth() / 2f, y = getHeight() / 2f;
                    light(canvas, image, x, y, x, y);
                }
                super.onDraw(canvas);
            }
        };
    }

    static Bitmap load(Context context, Channel channel) throws IOException {
        String key = channel.input + ":" + channel.id + ":" + channel.logoKey;
        Bitmap image = cache.get(key);
        if (image != null) return image;
        try {
            image = decode(ImageDecoder.createSource(context.getContentResolver(),
                    TvContract.buildChannelLogoUri(channel.id)));
        } catch (IOException | RuntimeException missing) {
            if (channel.logoKey.isEmpty()) return null;
            image = decode(ImageDecoder.createSource(context.getAssets(), "logos/" + channel.logoKey + ".png"));
        }
        int w = image.getWidth(), h = image.getHeight();
        int[] pixels = new int[w * h];
        image.getPixels(pixels, 0, w, 0, 0, w, h);
        lights.put(image, LogoLight.opacity(pixels));
        cache.put(key, image);
        return image;
    }

    private static Bitmap decode(ImageDecoder.Source source) throws IOException {
        return ImageDecoder.decodeBitmap(source, (decoder, info, src) -> {
            int size = Math.max(info.getSize().getWidth(), info.getSize().getHeight());
            decoder.setTargetSampleSize(Math.max(1, (size + 127) / 128));
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
        });
    }
}
