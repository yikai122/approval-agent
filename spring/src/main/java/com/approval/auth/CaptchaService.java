package com.approval.auth;

import com.approval.auth.dto.CaptchaView;
import com.approval.security.SessionKeys;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Service;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;

import javax.imageio.ImageIO;

/**
 * 图形验证码：生成 PNG（Base64）并把答案存在 Session 中，一次性使用、2 分钟过期。
 */
@Service
public class CaptchaService {

    /** 去掉 0/O/1/I/l/2/Z 等易混淆字符。 */
    private static final char[] ALPHABET = "ACDEFGHJKLMNPQRSTUVWXY34567".toCharArray();
    private static final int LENGTH = 4;
    private static final Duration TTL = Duration.ofMinutes(2);
    private static final int WIDTH = 120;
    private static final int HEIGHT = 40;
    private static final String DATA_PREFIX = "data:image/png;base64,";

    private final SecureRandom random = new SecureRandom();

    public CaptchaView generate(HttpSession session) {
        String code = randomCode();
        session.setAttribute(SessionKeys.CAPTCHA_CODE, code);
        session.setAttribute(SessionKeys.CAPTCHA_EXPIRES_AT, System.currentTimeMillis() + TTL.toMillis());
        return new CaptchaView(DATA_PREFIX + render(code), (int) TTL.toSeconds());
    }

    /**
     * 校验并立即作废验证码，避免同一个码被反复试探。
     */
    public boolean verify(HttpSession session, String input) {
        if (session == null || input == null || input.isBlank()) {
            return false;
        }
        Object code = session.getAttribute(SessionKeys.CAPTCHA_CODE);
        Object expiresAt = session.getAttribute(SessionKeys.CAPTCHA_EXPIRES_AT);
        session.removeAttribute(SessionKeys.CAPTCHA_CODE);
        session.removeAttribute(SessionKeys.CAPTCHA_EXPIRES_AT);
        if (code == null || !(expiresAt instanceof Long deadline)) {
            return false;
        }
        if (System.currentTimeMillis() > deadline) {
            return false;
        }
        return code.toString().equalsIgnoreCase(input.trim());
    }

    String randomCode() {
        StringBuilder builder = new StringBuilder(LENGTH);
        for (int i = 0; i < LENGTH; i++) {
            builder.append(ALPHABET[random.nextInt(ALPHABET.length)]);
        }
        return builder.toString();
    }

    private String render(String code) {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(new Color(245, 247, 251));
            g.fillRect(0, 0, WIDTH, HEIGHT);

            // 干扰线
            g.setStroke(new BasicStroke(1.2f));
            for (int i = 0; i < 6; i++) {
                g.setColor(randomColor(150, 210));
                g.drawLine(random.nextInt(WIDTH), random.nextInt(HEIGHT),
                        random.nextInt(WIDTH), random.nextInt(HEIGHT));
            }

            // 噪点
            for (int i = 0; i < 60; i++) {
                g.setColor(randomColor(160, 220));
                g.fillRect(random.nextInt(WIDTH), random.nextInt(HEIGHT), 1, 1);
            }

            // 字符，逐个轻微旋转与位移
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 26));
            int step = WIDTH / (LENGTH + 1);
            for (int i = 0; i < code.length(); i++) {
                AffineTransform original = g.getTransform();
                double angle = (random.nextDouble() - 0.5) * 0.5;
                int x = step * (i + 1);
                int y = HEIGHT / 2 + 9 + random.nextInt(5) - 2;
                g.rotate(angle, x, y);
                g.setColor(randomColor(20, 110));
                g.drawString(String.valueOf(code.charAt(i)), x - 8, y);
                g.setTransform(original);
            }
        } finally {
            g.dispose();
        }

        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", out);
            return Base64.getEncoder().encodeToString(out.toByteArray());
        } catch (IOException ex) {
            throw new IllegalStateException("验证码图片生成失败", ex);
        }
    }

    private Color randomColor(int min, int max) {
        int bound = max - min;
        return new Color(min + random.nextInt(bound), min + random.nextInt(bound), min + random.nextInt(bound));
    }
}
