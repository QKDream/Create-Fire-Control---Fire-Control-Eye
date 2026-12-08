package com.qkdream.firecontrolcompat;

import java.io.ByteArrayOutputStream;
import java.util.zip.Inflater;

/**
 * 只做一件事的 PNG 探针：<b>尺寸 + 非透明像素数</b>，用来证明"物品图标真的存在、真的画了东西"。
 *
 * <h2>为什么不用 {@code ImageIO}</h2>
 *
 * <p>{@code javax.imageio} 在 {@code java.desktop} 模块里。Minecraft 的专用服务端运行时不保证
 * 带这个模块，{@code ImageIO.read} 会抛 {@code NoClassDefFoundError}，而这条日志恰恰是在
 * {@code commonSetup} 里打的（两端都会跑）。这里只用 {@code java.util.zip.Inflater}（{@code java.base}），
 * 依赖为零。</p>
 *
 * <p>支持的正是本模组自己生成的那一种：<b>8 bit/通道、非隔行</b>的灰度/灰度+α/RGB/RGBA
 * （colorType 0/2/4/6）。其它格式返回 {@code null}，调用方打 {@code opaque=unsupported}，
 * 绝不假装成功。</p>
 */
public final class PngProbe {

    private PngProbe() {
    }

    /**
     * @return {@code {width, height, opaquePixels}}，读不出来返回 {@code null}
     */
    public static int[] sizeAndOpaque(byte[] png) {
        if (png == null || png.length < 33) {
            return null;
        }
        // 签名 89 50 4E 47 0D 0A 1A 0A
        if ((png[0] & 0xFF) != 0x89 || png[1] != 'P' || png[2] != 'N' || png[3] != 'G') {
            return null;
        }
        int width = 0;
        int height = 0;
        int bitDepth = 0;
        int colorType = -1;
        int interlace = 0;
        ByteArrayOutputStream idat = new ByteArrayOutputStream();
        int pos = 8;
        while (pos + 8 <= png.length) {
            int length = readInt(png, pos);
            if (length < 0 || pos + 12 + length > png.length) {
                break;
            }
            String type = new String(png, pos + 4, 4, java.nio.charset.StandardCharsets.US_ASCII);
            int data = pos + 8;
            if ("IHDR".equals(type)) {
                width = readInt(png, data);
                height = readInt(png, data + 4);
                bitDepth = png[data + 8] & 0xFF;
                colorType = png[data + 9] & 0xFF;
                interlace = png[data + 12] & 0xFF;
            } else if ("IDAT".equals(type)) {
                idat.write(png, data, length);
            } else if ("IEND".equals(type)) {
                break;
            }
            pos = data + length + 4; // 跳过 CRC
        }
        if (width <= 0 || height <= 0 || bitDepth != 8 || interlace != 0) {
            return null;
        }
        int channels;
        int alphaOffset;
        switch (colorType) {
            case 0 -> { channels = 1; alphaOffset = -1; }   // 灰度
            case 2 -> { channels = 3; alphaOffset = -1; }   // RGB
            case 4 -> { channels = 2; alphaOffset = 1; }    // 灰度 + α
            case 6 -> { channels = 4; alphaOffset = 3; }    // RGBA
            default -> {
                return null;
            }
        }
        byte[] raw = inflate(idat.toByteArray(), height * (1 + width * channels));
        if (raw == null) {
            return null;
        }
        int stride = width * channels;
        byte[] line = new byte[stride];
        byte[] previous = new byte[stride];
        int opaque = 0;
        int offset = 0;
        for (int y = 0; y < height; y++) {
            if (offset + 1 + stride > raw.length) {
                return null;
            }
            int filter = raw[offset++] & 0xFF;
            System.arraycopy(raw, offset, line, 0, stride);
            offset += stride;
            if (!unfilter(filter, line, previous, channels)) {
                return null;
            }
            for (int x = 0; x < width; x++) {
                int value = alphaOffset < 0 ? 255 : (line[x * channels + alphaOffset] & 0xFF);
                if (value > 8) {
                    opaque++;
                }
            }
            byte[] swap = previous;
            previous = line;
            line = swap;
        }
        return new int[]{width, height, opaque};
    }

    private static boolean unfilter(int filter, byte[] line, byte[] previous, int bpp) {
        switch (filter) {
            case 0 -> {
                return true;
            }
            case 1 -> {
                for (int i = bpp; i < line.length; i++) {
                    line[i] = (byte) (line[i] + line[i - bpp]);
                }
                return true;
            }
            case 2 -> {
                for (int i = 0; i < line.length; i++) {
                    line[i] = (byte) (line[i] + previous[i]);
                }
                return true;
            }
            case 3 -> {
                for (int i = 0; i < line.length; i++) {
                    int left = i >= bpp ? (line[i - bpp] & 0xFF) : 0;
                    int up = previous[i] & 0xFF;
                    line[i] = (byte) (line[i] + ((left + up) >>> 1));
                }
                return true;
            }
            case 4 -> {
                for (int i = 0; i < line.length; i++) {
                    int left = i >= bpp ? (line[i - bpp] & 0xFF) : 0;
                    int up = previous[i] & 0xFF;
                    int upLeft = i >= bpp ? (previous[i - bpp] & 0xFF) : 0;
                    line[i] = (byte) (line[i] + paeth(left, up, upLeft));
                }
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    private static int paeth(int a, int b, int c) {
        int p = a + b - c;
        int pa = Math.abs(p - a);
        int pb = Math.abs(p - b);
        int pc = Math.abs(p - c);
        if (pa <= pb && pa <= pc) {
            return a;
        }
        return pb <= pc ? b : c;
    }

    private static byte[] inflate(byte[] compressed, int expected) {
        try {
            Inflater inflater = new Inflater();
            inflater.setInput(compressed);
            byte[] buffer = new byte[Math.max(64, expected)];
            int written = 0;
            while (!inflater.finished() && written < buffer.length) {
                int n = inflater.inflate(buffer, written, buffer.length - written);
                if (n == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) {
                        break;
                    }
                }
                written += n;
            }
            inflater.end();
            if (written < expected) {
                byte[] shortBuffer = new byte[written];
                System.arraycopy(buffer, 0, shortBuffer, 0, written);
                return shortBuffer;
            }
            byte[] exact = new byte[written];
            System.arraycopy(buffer, 0, exact, 0, written);
            return exact;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static int readInt(byte[] data, int offset) {
        if (offset + 4 > data.length) {
            return -1;
        }
        return ((data[offset] & 0xFF) << 24) | ((data[offset + 1] & 0xFF) << 16)
                | ((data[offset + 2] & 0xFF) << 8) | (data[offset + 3] & 0xFF);
    }
}
