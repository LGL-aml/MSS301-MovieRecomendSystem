package com.movie.userservice.util;

import com.movie.userservice.enums.DevicePlatform;
import com.movie.userservice.enums.DeviceType;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Classifies a client from its User-Agent into device type, platform, and browser.
 * <p>
 * Web UAs cannot reliably tell a Windows desktop tower from a Windows laptop, nor
 * a MacBook from an iMac — both are labeled {@link DeviceType#LAPTOP} with platform
 * {@link DevicePlatform#WINDOWS} / {@link DevicePlatform#MACOS}. Display names use
 * the product-facing labels "Laptop Windows" and "MacBook".
 */
public final class DeviceClassifier {

    private static final Pattern TV_PATTERN = Pattern.compile(
            "smart[- ]?tv|smarttv|hbbtv|apple\\s?tv|android\\s?tv|\\btv\\b|tizen|web0?s|bravia|viera|aftb|aftm|aftt|googletv|chromium.*tv",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern TABLET_PATTERN = Pattern.compile(
            "ipad|tablet|kindle|silk|playbook",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern MOBILE_PATTERN = Pattern.compile(
            "iphone|ipod|android.*mobile|windows phone|mobile safari|\\bmobi\\b",
            Pattern.CASE_INSENSITIVE);

    private DeviceClassifier() {
    }

    public record Classification(
            DeviceType deviceType,
            DevicePlatform platform,
            String browser,
            String displayName
    ) {
    }

    /**
     * Classify from User-Agent. Optional client hints refine ambiguous cases
     * (e.g. Client Hints / navigator.userAgentData) but never override a clear TV/mobile UA.
     */
    public static Classification classify(String userAgent, String hintType, String hintPlatform, String hintBrowser) {
        String ua = userAgent == null ? "" : userAgent;
        String lower = ua.toLowerCase(Locale.ROOT);

        DeviceType type = detectType(lower);
        DevicePlatform platform = detectPlatform(lower, type);
        String browser = detectBrowser(ua);

        DeviceType hintedType = DeviceType.fromHint(hintType);
        DevicePlatform hintedPlatform = DevicePlatform.fromHint(hintPlatform);
        if (type == DeviceType.UNKNOWN && hintedType != null) {
            type = hintedType;
        }
        if (platform == DevicePlatform.UNKNOWN && hintedPlatform != null) {
            platform = hintedPlatform;
        }
        if ((browser == null || browser.isBlank() || "Trình duyệt".equals(browser))
                && hintBrowser != null && !hintBrowser.isBlank()) {
            browser = hintBrowser.trim();
        }

        String displayName = buildDisplayName(browser, type, platform);
        return new Classification(type, platform, browser, displayName);
    }

    public static Classification classify(String userAgent) {
        return classify(userAgent, null, null, null);
    }

    private static DeviceType detectType(String lowerUa) {
        if (lowerUa.isBlank()) {
            return DeviceType.UNKNOWN;
        }
        if (TV_PATTERN.matcher(lowerUa).find()) {
            return DeviceType.TV;
        }
        if (TABLET_PATTERN.matcher(lowerUa).find()) {
            return DeviceType.TABLET;
        }
        // Native Flutter / LauPhim mobile clients.
        if (lowerUa.contains("lauphimmobile") || lowerUa.contains("flutter")) {
            if (lowerUa.contains("ipad") || lowerUa.contains("tablet")) {
                return DeviceType.TABLET;
            }
            return DeviceType.MOBILE;
        }
        // Android without "Mobile" is typically a tablet; with "Mobile" a phone.
        // Avoid treating product name "LauPhimMobile" as the Android Mobile token —
        // that case is handled above.
        if (lowerUa.contains("android")) {
            return lowerUa.contains("mobile") ? DeviceType.MOBILE : DeviceType.TABLET;
        }
        if (MOBILE_PATTERN.matcher(lowerUa).find()) {
            return DeviceType.MOBILE;
        }
        if (lowerUa.contains("windows")
                || lowerUa.contains("macintosh")
                || lowerUa.contains("mac os")
                || lowerUa.contains("cros")
                || lowerUa.contains("linux")
                || lowerUa.contains("x11")) {
            return DeviceType.LAPTOP;
        }
        return DeviceType.UNKNOWN;
    }

    private static DevicePlatform detectPlatform(String lowerUa, DeviceType type) {
        if (type == DeviceType.TV) {
            if (lowerUa.contains("android")) {
                return DevicePlatform.ANDROID;
            }
            if (lowerUa.contains("tizen") || lowerUa.contains("web0s") || lowerUa.contains("webos")
                    || lowerUa.contains("bravia") || lowerUa.contains("viera") || lowerUa.contains("hbbtv")) {
                return DevicePlatform.SMART_TV;
            }
            if (lowerUa.contains("apple tv") || lowerUa.contains("appletv") || lowerUa.contains("tv safari")) {
                return DevicePlatform.IOS;
            }
            return DevicePlatform.SMART_TV;
        }
        if (lowerUa.contains("windows phone") || lowerUa.contains("windows nt") || lowerUa.contains("windows")) {
            return DevicePlatform.WINDOWS;
        }
        if (lowerUa.contains("android")) {
            return DevicePlatform.ANDROID;
        }
        if (lowerUa.contains("iphone") || lowerUa.contains("ipad") || lowerUa.contains("ipod")
                || lowerUa.contains("ios") || lowerUa.contains("cfnetwork")) {
            return DevicePlatform.IOS;
        }
        if (lowerUa.contains("cros")) {
            return DevicePlatform.CHROME_OS;
        }
        if (lowerUa.contains("macintosh") || lowerUa.contains("mac os")) {
            return DevicePlatform.MACOS;
        }
        if (lowerUa.contains("linux") || lowerUa.contains("x11")) {
            return DevicePlatform.LINUX;
        }
        return DevicePlatform.UNKNOWN;
    }

    private static String detectBrowser(String ua) {
        if (ua == null || ua.isBlank()) {
            return "Trình duyệt";
        }
        String lower = ua.toLowerCase(Locale.ROOT);
        if (lower.contains("lauphimmobile") || lower.contains("flutter")) {
            return "LauPhim App";
        }
        // Order matters: Edge/Opera/Samsung include Chrome tokens.
        if (ua.contains("Edg/") || ua.contains("EdgA/") || ua.contains("EdgiOS/")) {
            return "Edge";
        }
        if (ua.contains("OPR/") || ua.contains("Opera")) {
            return "Opera";
        }
        if (ua.contains("SamsungBrowser")) {
            return "Samsung Internet";
        }
        if (ua.contains("Firefox/") || ua.contains("FxiOS/")) {
            return "Firefox";
        }
        if (ua.contains("Chrome/") || ua.contains("CriOS/")) {
            return "Chrome";
        }
        if (ua.contains("Safari/") && !ua.contains("Chrome") && !ua.contains("Chromium")) {
            return "Safari";
        }
        return "Trình duyệt";
    }

    /**
     * Product-facing Vietnamese label, e.g. "Chrome trên Laptop Windows", "Safari trên MacBook".
     */
    public static String buildDisplayName(String browser, DeviceType type, DevicePlatform platform) {
        String browserLabel = (browser == null || browser.isBlank()) ? "Trình duyệt" : browser;
        return browserLabel + " trên " + platformLabel(type, platform);
    }

    public static String platformLabel(DeviceType type, DevicePlatform platform) {
        if (type == DeviceType.TV) {
            return "Smart TV";
        }
        if (platform == null) {
            return "Thiết bị";
        }
        return switch (platform) {
            case WINDOWS -> type == DeviceType.MOBILE ? "Windows Phone" : "Laptop Windows";
            case MACOS -> "MacBook";
            case IOS -> type == DeviceType.TABLET ? "iPad" : "iPhone";
            case ANDROID -> type == DeviceType.TABLET ? "Máy tính bảng Android"
                    : type == DeviceType.TV ? "Android TV" : "Android";
            case LINUX -> "Laptop Linux";
            case CHROME_OS -> "Chromebook";
            case SMART_TV -> "Smart TV";
            case UNKNOWN -> switch (type == null ? DeviceType.UNKNOWN : type) {
                case MOBILE -> "Điện thoại";
                case TABLET -> "Máy tính bảng";
                case LAPTOP -> "Laptop";
                case TV -> "Smart TV";
                case UNKNOWN -> "Thiết bị";
            };
        };
    }
}
