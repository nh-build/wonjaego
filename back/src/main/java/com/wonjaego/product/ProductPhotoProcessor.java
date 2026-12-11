package com.wonjaego.product;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import lombok.extern.slf4j.Slf4j;
import net.coobird.thumbnailator.Thumbnails;
import org.springframework.stereotype.Component;

/**
 * 상품 사진 한 장을 저장할 두 파일(축소본·썸네일)로 만든다(ADR 0012). 업로드와 기존 사진 일회성 작업이 함께 쓴다.
 * - 축소본: 긴 변이 1600px 을 넘으면 1600px JPEG 로 줄인다(EXIF 방향 반영). 그 이하는 받은 바이트 그대로.
 * - 썸네일: 축소본에서 만든 긴 변 300px 이하의 JPEG(작은 사진은 키우지 않는다).
 * 원본은 한 번만 디코딩하고, JPEG 로 바꿀 때는 흰 배경 위에 그려 투명한 부분이 검게 변하지 않게 한다.
 */
@Slf4j
@Component
public class ProductPhotoProcessor {

    public static final Set<String> ACCEPTED_CONTENT_TYPES = Set.of("image/jpeg", "image/png", "image/webp");
    public static final int MAX_DIMENSION = 1600;
    public static final int THUMBNAIL_DIMENSION = 300;
    // 디코딩 전에 크기만 읽어 막는다 — 작은 파일이 거대한 해상도로 풀려 메모리를 다 쓰는 것을 방지.
    static final long MAX_PIXELS = 40_000_000L;
    private static final float PHOTO_JPEG_QUALITY = 0.85f;
    private static final float THUMBNAIL_JPEG_QUALITY = 0.8f;
    // Content-Type 이 아니라 실제 내용의 형식으로 판단한다(ImageIO 리더의 형식 이름 → 저장 확장자).
    private static final Map<String, String> EXTENSION_BY_FORMAT = Map.of(
            "jpeg", ".jpg", "png", ".png", "webp", ".webp");
    private static final String JPEG_EXTENSION = ".jpg";

    static {
        // 실행 jar 안의 ImageIO 플러그인(WebP)을 JVM 에 한 번 등록한다.
        ImageIO.scanForPlugins();
    }

    // shrunk: 축소본이 원본보다 작게 다시 만들어졌는가(아니면 photo 는 받은 바이트 그대로).
    public record ProcessedPhoto(byte[] photo, String photoExtension, boolean shrunk,
                                 byte[] thumbnail, String thumbnailExtension) {
    }

    private record Header(String extension, int longSide) {
    }

    public ProcessedPhoto process(byte[] original) {
        Header header = readHeader(original);
        BufferedImage upright = decodeUpright(original, Math.min(1.0, (double) MAX_DIMENSION / header.longSide()));

        boolean shrunk = header.longSide() > MAX_DIMENSION;
        byte[] photo = shrunk ? toJpeg(upright, PHOTO_JPEG_QUALITY) : original;
        String photoExtension = shrunk ? JPEG_EXTENSION : header.extension();

        int uprightLongSide = Math.max(upright.getWidth(), upright.getHeight());
        BufferedImage thumbnail = resize(upright, Math.min(1.0, (double) THUMBNAIL_DIMENSION / uprightLongSide));
        return new ProcessedPhoto(photo, photoExtension, shrunk, toJpeg(thumbnail, THUMBNAIL_JPEG_QUALITY), JPEG_EXTENSION);
    }

    private Header readHeader(byte[] bytes) {
        try (ImageInputStream input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw unreadable();
            }
            ImageReader reader = readers.next();
            try {
                String extension = EXTENSION_BY_FORMAT.get(reader.getFormatName().toLowerCase(Locale.ROOT));
                if (extension == null) {
                    throw unreadable(); // GIF·BMP 등을 image/jpeg 로 보낸 경우
                }
                reader.setInput(input, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if ((long) width * height > MAX_PIXELS) {
                    throw new InvalidPhotoException("사진 해상도가 너무 큽니다. 4,000만 화소 이하만 올릴 수 있습니다.");
                }
                return new Header(extension, Math.max(width, height));
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException e) {
            if (e instanceof InvalidPhotoException invalid) {
                throw invalid;
            }
            log.debug("상품 사진 헤더를 읽지 못함", e);
            throw unreadable();
        }
    }

    // Thumbnailator 가 EXIF 방향을 반영해 돌린 뒤 비율대로 줄인다(scale 1.0 이면 크기 그대로).
    // 헤더는 읽혔지만 본문이 깨진 파일은 디코딩 중 실패한다 — 형식 오류로 돌려주되 원인은 남긴다.
    private static BufferedImage decodeUpright(byte[] original, double scale) {
        try {
            return Thumbnails.of(new ByteArrayInputStream(original)).scale(scale).asBufferedImage();
        } catch (IOException | RuntimeException e) {
            log.warn("상품 사진 디코딩 실패 — 형식 오류로 거부", e);
            throw unreadable();
        }
    }

    private static BufferedImage resize(BufferedImage image, double scale) {
        try {
            return Thumbnails.of(image).scale(scale).asBufferedImage();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static byte[] toJpeg(BufferedImage image, float quality) {
        BufferedImage rgb = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = rgb.createGraphics();
        graphics.setColor(Color.WHITE);
        graphics.fillRect(0, 0, rgb.getWidth(), rgb.getHeight());
        graphics.drawImage(image, 0, 0, null);
        graphics.dispose();

        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (MemoryCacheImageOutputStream output = new MemoryCacheImageOutputStream(out)) {
            writer.setOutput(output);
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(quality);
            writer.write(null, new IIOImage(rgb, null, null), param);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            writer.dispose();
        }
        return out.toByteArray();
    }

    private static InvalidPhotoException unreadable() {
        return new InvalidPhotoException("JPEG, PNG, WebP 형식만 업로드할 수 있습니다.");
    }
}
