package com.wonjaego.testsupport;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Base64;
import javax.imageio.ImageIO;
import org.springframework.mock.web.MockMultipartFile;

/** 테스트 안에서 만드는 상품 사진. 큰 바이너리 파일을 저장소에 두지 않는다. */
public final class TestImages {

    // 브라우저 캔버스로 만든 400x200 WebP(왼쪽 빨강, 오른쪽 파랑). Java 에는 WebP 쓰기가 없어 문자열로 둔다.
    private static final String WEBP_400x200 =
            "UklGRiQDAABXRUJQVlA4WAoAAAAgAAAAjwEAxwAASUNDUMgBAAAAAAHIAAAAAAQwAABtbnRyUkdCIFhZWiAH4AABAAEAAAAAAABhY3NwAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAQAA9tYAAQAAAADTLQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAlkZXNjAAAA8AAAACRyWFlaAAABFAAAABRnWFlaAAABKAAAABRiWFlaAAABPAAAABR3dHB0AAABUAAAABRyVFJDAAABZAAAAChnVFJDAAABZAAAAChiVFJDAAABZAAAAChjcHJ0AAABjAAAADxtbHVjAAAAAAAAAAEAAAAMZW5VUwAAAAgAAAAcAHMAUgBHAEJYWVogAAAAAAAAb6IAADj1AAADkFhZWiAAAAAAAABimQAAt4UAABjaWFlaIAAAAAAAACSgAAAPhAAAts9YWVogAAAAAAAA9tYAAQAAAADTLXBhcmEAAAAAAAQAAAACZmYAAPKnAAANWQAAE9AAAApbAAAAAAAAAABtbHVjAAAAAAAAAAEAAAAMZW5VUwAAACAAAAAcAEcAbwBvAGcAbABlACAASQBuAGMALgAgADIAMAAxADZWUDggNgEAAJAYAJ0BKpAByAA+0WivUqgmJCKhaAEAGglpbuF2sQNAB+IHyuEB+Kv4AAAxzJkyZLyfNmzZs2bOxan3QYSalo8uGD95x3wxKPrTYzlCMwfr169evXr16lZMELFixYsYnvEyZLNkwQsWLFizHenTp0q5QjFAgQIECFjFAgJZcObNmzZs2bNmzZkf0vIWLFixiiWTJkx5yhGKBAgQIECBAgPiMP7NmzZs2bNmzZsGyYIWLFixZkETJkyWbJghYsWLFixYsWLBuUIxQIEB8AAA/v8+VWnhodkzXP0+lEFoD6qHNT2E7p8Z9j+uf/WA/IBEjTtPZPq4rdDeAgPat0N4CA9q3Q3gIFj7hw2c5JF5hOCl10iamdo7A2TTUlBy92iisgvGoMBqoP3BGTkQi5gNVB+4IyYAAAA=";

    private TestImages() {
    }

    /** 위쪽 절반 빨강, 아래쪽 절반 파랑인 JPEG. */
    public static byte[] jpeg(int width, int height) {
        return write(twoTone(width, height, BufferedImage.TYPE_INT_RGB), "jpg");
    }

    /** 가운데만 빨강이고 나머지는 투명한 PNG. */
    public static byte[] transparentPng(int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setColor(Color.RED);
        g.fillRect(width / 4, height / 4, width / 2, height / 2);
        g.dispose();
        return write(image, "png");
    }

    /** 저장된 픽셀은 width x height(위 빨강, 아래 파랑)이고 EXIF Orientation=6(시계 방향 90° 회전해서 볼 것)인 JPEG. */
    public static byte[] jpegRotated90(int width, int height) {
        byte[] jpeg = jpeg(width, height);
        byte[] tiff = {0x49, 0x49, 0x2a, 0x00, 0x08, 0x00, 0x00, 0x00, 0x01, 0x00,
                0x12, 0x01, 0x03, 0x00, 0x01, 0x00, 0x00, 0x00, 0x06, 0x00, 0x00, 0x00,
                0x00, 0x00, 0x00, 0x00};
        byte[] exifHeader = {'E', 'x', 'i', 'f', 0, 0};
        int segmentLength = 2 + exifHeader.length + tiff.length;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(jpeg, 0, 2); // SOI
        out.write(0xff);
        out.write(0xe1);
        out.write(segmentLength >> 8);
        out.write(segmentLength & 0xff);
        out.writeBytes(exifHeader);
        out.writeBytes(tiff);
        out.write(jpeg, 2, jpeg.length - 2);
        return out.toByteArray();
    }

    /** 헤더만 있는 PNG: 크기는 width x height 라고 적혀 있지만 픽셀 데이터는 없다(디코딩 전 크기 검사용). */
    public static byte[] pngHeaderOnly(int width, int height) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n'});
        java.nio.ByteBuffer ihdr = java.nio.ByteBuffer.allocate(13)
                .putInt(width).putInt(height).put((byte) 8).put((byte) 2).put((byte) 0).put((byte) 0).put((byte) 0);
        writeChunk(out, "IHDR", ihdr.array());
        writeChunk(out, "IEND", new byte[0]);
        return out.toByteArray();
    }

    public static byte[] gif(int width, int height) {
        return write(twoTone(width, height, BufferedImage.TYPE_INT_RGB), "gif");
    }

    private static void writeChunk(ByteArrayOutputStream out, String type, byte[] data) {
        java.util.zip.CRC32 crc = new java.util.zip.CRC32();
        crc.update(type.getBytes());
        crc.update(data);
        out.writeBytes(java.nio.ByteBuffer.allocate(4).putInt(data.length).array());
        out.writeBytes(type.getBytes());
        out.writeBytes(data);
        out.writeBytes(java.nio.ByteBuffer.allocate(4).putInt((int) crc.getValue()).array());
    }

    public static byte[] webp400x200() {
        return Base64.getDecoder().decode(WEBP_400x200);
    }

    public static MockMultipartFile photo(String filename, String contentType, byte[] bytes) {
        return new MockMultipartFile("photo", filename, contentType, bytes);
    }

    /** 상품 등록에 쓰는 평범한 작은 JPEG 사진. */
    public static MockMultipartFile smallJpegPhoto(String filename) {
        return photo(filename, "image/jpeg", jpeg(120, 80));
    }

    public static BufferedImage read(byte[] bytes) {
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
            if (image == null) {
                throw new IllegalStateException("이미지로 읽을 수 없는 응답");
            }
            return image;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static BufferedImage twoTone(int width, int height, int type) {
        BufferedImage image = new BufferedImage(width, height, type);
        Graphics2D g = image.createGraphics();
        g.setColor(Color.RED);
        g.fillRect(0, 0, width, height / 2);
        g.setColor(Color.BLUE);
        g.fillRect(0, height / 2, width, height - height / 2);
        g.dispose();
        return image;
    }

    private static byte[] write(BufferedImage image, String format) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(image, format, out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
