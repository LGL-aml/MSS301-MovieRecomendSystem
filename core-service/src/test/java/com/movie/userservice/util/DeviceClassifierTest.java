package com.movie.userservice.util;

import com.movie.userservice.enums.DevicePlatform;
import com.movie.userservice.enums.DeviceType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DeviceClassifierTest {

    @Test
    void classifiesWindowsLaptopChrome() {
        String ua = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
                + "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";
        var result = DeviceClassifier.classify(ua);
        assertEquals(DeviceType.LAPTOP, result.deviceType());
        assertEquals(DevicePlatform.WINDOWS, result.platform());
        assertEquals("Chrome", result.browser());
        assertEquals("Chrome trên Laptop Windows", result.displayName());
    }

    @Test
    void classifiesMacBookSafari() {
        String ua = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 "
                + "(KHTML, like Gecko) Version/17.0 Safari/605.1.15";
        var result = DeviceClassifier.classify(ua);
        assertEquals(DeviceType.LAPTOP, result.deviceType());
        assertEquals(DevicePlatform.MACOS, result.platform());
        assertEquals("Safari", result.browser());
        assertEquals("Safari trên MacBook", result.displayName());
    }

    @Test
    void classifiesIPhone() {
        String ua = "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 "
                + "(KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/604.1";
        var result = DeviceClassifier.classify(ua);
        assertEquals(DeviceType.MOBILE, result.deviceType());
        assertEquals(DevicePlatform.IOS, result.platform());
        assertEquals("Safari", result.browser());
        assertEquals("Safari trên iPhone", result.displayName());
    }

    @Test
    void classifiesIPadAsTablet() {
        String ua = "Mozilla/5.0 (iPad; CPU OS 17_0 like Mac OS X) AppleWebKit/605.1.15 "
                + "(KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/604.1";
        var result = DeviceClassifier.classify(ua);
        assertEquals(DeviceType.TABLET, result.deviceType());
        assertEquals(DevicePlatform.IOS, result.platform());
        assertEquals("Safari trên iPad", result.displayName());
    }

    @Test
    void classifiesAndroidPhone() {
        String ua = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 "
                + "(KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36";
        var result = DeviceClassifier.classify(ua);
        assertEquals(DeviceType.MOBILE, result.deviceType());
        assertEquals(DevicePlatform.ANDROID, result.platform());
        assertEquals("Chrome", result.browser());
    }

    @Test
    void classifiesAndroidTv() {
        String ua = "Mozilla/5.0 (Linux; Android 11; SMART TV Build/RTM6.230109.123) "
                + "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/94.0.4606.61 Safari/537.36";
        var result = DeviceClassifier.classify(ua);
        assertEquals(DeviceType.TV, result.deviceType());
        assertEquals("Chrome trên Smart TV", result.displayName());
    }

    @Test
    void classifiesEdgeOnWindows() {
        String ua = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
                + "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36 Edg/120.0.0.0";
        var result = DeviceClassifier.classify(ua);
        assertEquals("Edge", result.browser());
        assertEquals(DevicePlatform.WINDOWS, result.platform());
    }

    @Test
    void usesClientHintsWhenUaUnknown() {
        var result = DeviceClassifier.classify("", "MOBILE", "ANDROID", "Chrome");
        assertEquals(DeviceType.MOBILE, result.deviceType());
        assertEquals(DevicePlatform.ANDROID, result.platform());
        assertEquals("Chrome", result.browser());
    }

    @Test
    void classifiesFlutterAndroidApp() {
        String ua = "LauPhimMobile/1.0 (Android 14; sdk_gphone64_x86_64) Flutter";
        var result = DeviceClassifier.classify(ua);
        assertEquals(DeviceType.MOBILE, result.deviceType());
        assertEquals(DevicePlatform.ANDROID, result.platform());
        assertEquals("LauPhim App", result.browser());
        assertEquals("LauPhim App trên Android", result.displayName());
    }

    @Test
    void classifiesFlutterIosApp() {
        String ua = "LauPhimMobile/1.0 (ios; Version 17.0) Flutter";
        var result = DeviceClassifier.classify(ua);
        assertEquals(DeviceType.MOBILE, result.deviceType());
        assertEquals(DevicePlatform.IOS, result.platform());
        assertEquals("LauPhim App", result.browser());
    }
}
