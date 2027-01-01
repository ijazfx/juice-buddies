package com.trigsoft.juicebuddies;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.Typeface;

/** Draws the buddy as a still picture, because a home screen widget cannot show the animated page. */
final class BuddyPainter {
    private static final int INK = 0xFF121A33;
    private static final int JUICE = 0xFFFFD92E;
    private static final float SIDE = 512; // the drawing's own units

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Typeface digits;
    private Canvas canvas;

    BuddyPainter(Typeface digits) {
        this.digits = digits;
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    Bitmap paint(Mood mood, int pixels) {
        Bitmap bitmap = Bitmap.createBitmap(pixels, pixels, Bitmap.Config.ARGB_8888);
        canvas = new Canvas(bitmap);
        canvas.scale(pixels / SIDE, pixels / SIDE);
        boolean sad = mood.face == Mood.Face.SAD;
        paint.setShader(new LinearGradient(0, 0, 0, SIDE, sad ? 0xFFE2533D : 0xFF12A79E,
                sad ? 0xFFC93A27 : 0xFF0A7F79, Shader.TileMode.CLAMP));
        paint.setStyle(Paint.Style.FILL);
        canvas.drawRoundRect(0, 0, SIDE, SIDE, 112, 112, paint);
        paint.setShader(null);

        canvas.save();
        canvas.translate(mood.charging ? 240 : 256, mood.charging ? 246 : 256);
        canvas.scale(.92f, .92f);
        canvas.translate(-256, -264);
        drawBody(mood.percent / 100f);
        drawFace(mood.face);
        drawLevel(mood);
        canvas.restore();
        if (mood.charging) drawBolt();
        return bitmap;
    }

    private void drawBody(float level) {
        Path body = new Path();
        body.moveTo(160, 96);
        body.lineTo(352, 96);
        body.quadTo(404, 96, 404, 148);
        body.cubicTo(404, 258, 422, 278, 422, 374);
        body.quadTo(422, 432, 364, 432);
        body.lineTo(148, 432);
        body.quadTo(90, 432, 90, 374);
        body.cubicTo(90, 278, 108, 258, 108, 148);
        body.quadTo(108, 96, 160, 96);
        body.close();
        fill(body, 0xFFFFF6DF);
        canvas.save();
        canvas.clipPath(body);
        float surface = 432 - 302 * level;
        fill(juice(surface - 18, -24), 0xFFF5A800);
        fill(juice(surface + 2, 24), JUICE);
        Path shine = new Path();
        shine.moveTo(134, 150);
        shine.quadTo(130, 190, 126, 224);
        stroke(shine, 0xBBFFFFFF, 15);
        canvas.restore();
        stroke(body, INK, 20);
    }

    private static Path juice(float y, float wave) {
        Path path = new Path();
        path.moveTo(80, y);
        for (int i = 0; i < 4; i++) path.rQuadTo(42, i % 2 == 0 ? wave : -wave, 84, 0);
        path.lineTo(416 + 20, 470);
        path.lineTo(80, 470);
        path.close();
        return path;
    }

    private void drawFace(Mood.Face face) {
        for (int side = -1; side <= 1; side += 2) {
            float x = 256 + side * 66;
            if (face == Mood.Face.GRIN) {
                Path eye = new Path();
                eye.moveTo(x - 30, 204);
                eye.quadTo(x, 162, x + 30, 204);
                stroke(eye, INK, 18);
            } else {
                circle(x, 196, 42, 0xFFFFFFFF);
                float pupil = face == Mood.Face.SAD ? 202 : 190;
                circle(x, pupil, 26, INK);
                circle(x - 9, pupil - 10, 9, 0xFFFFFFFF);
            }
            if (face == Mood.Face.SAD) {
                Path brow = new Path();
                brow.moveTo(256 + side * 104, 148);
                brow.lineTo(256 + side * 56, 130);
                stroke(brow, INK, 17);
            } else {
                paint.setColor(0xFFFF8F5A);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawOval(256 + side * 112 - 25, 230, 256 + side * 112 + 25, 266, paint);
            }
        }
        Path mouth = new Path();
        if (face == Mood.Face.SAD) {
            mouth.moveTo(226, 284);
            mouth.quadTo(256, 254, 286, 284);
            stroke(mouth, INK, 17);
            return;
        }
        mouth.moveTo(214, 246);
        mouth.lineTo(298, 246);
        mouth.quadTo(298, 298, 256, 298);
        mouth.quadTo(214, 298, 214, 246);
        mouth.close();
        fill(mouth, INK);
        Path tongue = new Path();
        tongue.moveTo(234, 287);
        tongue.quadTo(256, 267, 278, 287);
        tongue.quadTo(256, 305, 234, 287);
        fill(tongue, 0xFFFF5D7A);
    }

    private void drawLevel(Mood mood) {
        paint.setTypeface(digits);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setColor(INK);
        paint.setStyle(Paint.Style.FILL);
        String text = mood.percent + "%";
        paint.setTextSize(116);
        float room = mood.charging ? 216 : 268; // beside the bolt badge, or the whole belly
        paint.setTextSize(116 * Math.min(1, room / paint.measureText(text)));
        canvas.drawText(text, mood.charging ? 218 : 256, 400, paint);
    }

    private void drawBolt() {
        circle(406, 406, 60, 0xFFFFFFFF);
        Path ring = new Path();
        ring.addCircle(406, 406, 60, Path.Direction.CW);
        stroke(ring, INK, 17);
        Path bolt = new Path();
        bolt.moveTo(426, 354);
        bolt.lineTo(366, 416);
        bolt.lineTo(396, 416);
        bolt.lineTo(384, 458);
        bolt.lineTo(446, 392);
        bolt.lineTo(415, 392);
        bolt.close();
        fill(bolt, JUICE);
        stroke(bolt, INK, 10);
    }

    private void circle(float x, float y, float radius, int color) {
        paint.setColor(color);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(x, y, radius, paint);
    }

    private void fill(Path path, int color) {
        paint.setColor(color);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawPath(path, paint);
    }

    private void stroke(Path path, int color, float width) {
        paint.setColor(color);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(width);
        canvas.drawPath(path, paint);
    }
}
