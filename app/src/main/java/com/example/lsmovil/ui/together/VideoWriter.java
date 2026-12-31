package com.example.lsmovil.ui.together;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.media.Image;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaFormat;
import android.media.MediaMuxer;

import com.example.lsmovil.ui.widget.SignMovie;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;

/** Turns a movie into an MP4 file on the phone. Slow work: call it outside the main thread. */
final class VideoWriter {
    interface Progress {
        /** @return false to stop */
        boolean at(int frame, int total);
    }

    private static final String TYPE = MediaFormat.MIMETYPE_VIDEO_AVC;
    private static final int BIT_RATE = 2_500_000;
    private static final long WAIT_US = 10_000;
    /** An encoder that stays silent for this long is not going to answer. */
    private static final long GIVE_UP_MS = 8_000;

    private final int w = SignMovie.WIDTH, h = SignMovie.HEIGHT;
    private final int[] pixels = new int[w * h];
    private final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
    private MediaCodec codec;
    private MediaMuxer muxer;
    private int track = -1;

    /** @return false when it was stopped, with nothing left on disk */
    static boolean write(SignMovie movie, File out, Progress progress) throws IOException {
        boolean done = false;
        try {
            done = new VideoWriter().run(movie, out, progress);
            return done;
        } catch (IllegalStateException | IllegalArgumentException e) {
            // Encoders of some phones fail with unchecked exceptions.
            throw new IOException(e);
        } finally {
            if (!done && !out.delete()) {
                out.deleteOnExit();
            }
        }
    }

    private boolean run(SignMovie movie, File out, Progress progress) throws IOException {
        MediaFormat format = MediaFormat.createVideoFormat(TYPE, w, h);
        String name = new MediaCodecList(MediaCodecList.REGULAR_CODECS).findEncoderForFormat(format);
        if (name == null) {
            throw new IOException("No video encoder");
        }
        format.setInteger(MediaFormat.KEY_COLOR_FORMAT,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
        format.setInteger(MediaFormat.KEY_BIT_RATE, BIT_RATE);
        format.setInteger(MediaFormat.KEY_FRAME_RATE, SignMovie.FPS);
        format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
        Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        codec = MediaCodec.createByCodecName(name);
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            codec.start();
            muxer = new MediaMuxer(out.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            int total = movie.frames();
            for (int i = 0; i < total; i++) {
                if (!progress.at(i, total)) {
                    return false;
                }
                movie.draw(canvas, i);
                bitmap.getPixels(pixels, 0, w, 0, 0, w, h);
                int buffer = input();
                fill(codec.getInputImage(buffer));
                codec.queueInputBuffer(buffer, 0, w * h * 3 / 2, time(i), 0);
                drain(false);
            }
            codec.queueInputBuffer(input(), 0, 0, time(total), MediaCodec.BUFFER_FLAG_END_OF_STREAM);
            drain(true);
            if (track < 0) {
                throw new IOException("The encoder produced nothing");
            }
            muxer.stop();
            return true;
        } finally {
            codec.release();
            if (muxer != null) {
                muxer.release();
            }
            bitmap.recycle();
        }
    }

    private static long time(int frame) {
        return frame * 1_000_000L / SignMovie.FPS;
    }

    private int input() throws IOException {
        long end = System.currentTimeMillis() + GIVE_UP_MS;
        while (System.currentTimeMillis() < end) {
            int i = codec.dequeueInputBuffer(WAIT_US);
            if (i >= 0) {
                return i;
            }
            drain(false);
        }
        throw new IOException("The encoder stopped taking frames");
    }

    private void drain(boolean toTheEnd) throws IOException {
        long end = System.currentTimeMillis() + GIVE_UP_MS;
        while (true) {
            int i = codec.dequeueOutputBuffer(info, toTheEnd ? WAIT_US : 0);
            if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                track = muxer.addTrack(codec.getOutputFormat());
                muxer.start();
            } else if (i >= 0) {
                ByteBuffer data = codec.getOutputBuffer(i);
                boolean config = (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0;
                if (data != null && info.size > 0 && !config && track >= 0) {
                    data.position(info.offset).limit(info.offset + info.size);
                    muxer.writeSampleData(track, data, info);
                }
                codec.releaseOutputBuffer(i, false);
                if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                    return;
                }
                end = System.currentTimeMillis() + GIVE_UP_MS;
            } else if (i == MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (!toTheEnd) {
                    return;
                }
                if (System.currentTimeMillis() > end) {
                    throw new IOException("The encoder did not finish");
                }
            }
        }
    }

    /** RGB to the YUV layout of this encoder, whatever its strides are. */
    private void fill(Image image) throws IOException {
        if (image == null) {
            throw new IOException("The encoder does not take images");
        }
        Image.Plane[] planes = image.getPlanes();
        ByteBuffer y = planes[0].getBuffer(), u = planes[1].getBuffer(), v = planes[2].getBuffer();
        int yRow = planes[0].getRowStride(), yStep = planes[0].getPixelStride();
        int uRow = planes[1].getRowStride(), uStep = planes[1].getPixelStride();
        int vRow = planes[2].getRowStride(), vStep = planes[2].getPixelStride();
        for (int row = 0; row < h; row++) {
            for (int col = 0; col < w; col++) {
                int c = pixels[row * w + col];
                int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
                y.put(row * yRow + col * yStep, (byte) ((66 * r + 129 * g + 25 * b + 128 >> 8) + 16));
                if ((row & 1) == 0 && (col & 1) == 0) {
                    int at = row / 2, x = col / 2;
                    u.put(at * uRow + x * uStep, (byte) ((-38 * r - 74 * g + 112 * b + 128 >> 8) + 128));
                    v.put(at * vRow + x * vStep, (byte) ((112 * r - 94 * g - 18 * b + 128 >> 8) + 128));
                }
            }
        }
    }
}
