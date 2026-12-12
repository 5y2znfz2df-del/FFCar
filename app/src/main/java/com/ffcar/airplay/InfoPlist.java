package com.ffcar.airplay;

import java.io.UnsupportedEncodingException;
import java.util.LinkedHashMap;
import java.util.Map;

/** 生成 AirPlay 的 /info 响应（plist），iOS 靠它判断这台车机能不能投。 */
public final class InfoPlist {

    private InfoPlist() {
    }

    public static String build(String deviceId, String name, String publicKeyHex, String model) {
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        sb.append("<!DOCTYPE plist PUBLIC \"-//Apple//DTD PLIST 1.0//EN\" ");
        sb.append("\"http://www.apple.com/DTDs/PropertyList-1.0.dtd\">\n");
        sb.append("<plist version=\"1.0\"><dict>\n");
        put(sb, "deviceID", deviceId);
        put(sb, "features", "0x5A7FFFF7,0x1E");
        put(sb, "model", model);
        put(sb, "name", name);
        put(sb, "protocolVersion", "1.0");
        put(sb, "srcvers", "220.68");
        put(sb, "vv", "2");
        put(sb, "pi", "8a9c1f6e-0d3b-4c47-9a4e-1f2b3c4d5e6f");
        put(sb, "flags", "0x4");
        if (publicKeyHex != null) {
            put(sb, "pk", publicKeyHex);
        }
        sb.append("</dict></plist>\n");
        return sb.toString();
    }

    private static void put(StringBuilder sb, String key, String value) {
        sb.append("<key>").append(escape(key)).append("</key>");
        sb.append("<string>").append(escape(value)).append("</string>");
    }

    private static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    /** 供调试：把 plist 打印成 key=value。 */
    public static Map<String, String> asMap(String deviceId, String name) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("deviceID", deviceId);
        m.put("name", name);
        return m;
    }

    public static byte[] bytes(String s) {
        try {
            return s.getBytes("UTF-8");
        } catch (UnsupportedEncodingException e) {
            return s.getBytes();
        }
    }
}
