package com.ffcar.airplay;

import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Socket;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 一条 RTSP/HTTP 连接（AirPlay 把 RTSP 和 HTTP 混在一个端口上）。
 *
 * 文本请求和二进制交织帧（'$', channel, len）走同一条 TCP，所以要按首字节分派。
 */
public class RtspConnection {

    private static final String TAG = "FFCar/RTSP";

    private final AirPlayReceiver receiver;
    private final Socket socket;
    private final RtpStream.H264 h264 = new RtpStream.H264();

    private InputStream in;
    private OutputStream out;
    private volatile boolean alive = true;

    private boolean videoOverTcp;
    private int videoChannel;

    private DatagramSocket udp;
    private Thread udpThread;

    public RtspConnection(AirPlayReceiver receiver, Socket socket) {
        this.receiver = receiver;
        this.socket = socket;
    }

    public void start() {
        Thread t = new Thread(this::loop, "ffcar-rtsp");
        t.start();
    }

    private void loop() {
        try {
            in = socket.getInputStream();
            out = socket.getOutputStream();
            while (alive) {
                int b = in.read();
                if (b < 0) {
                    break;
                }
                if (b == '$') {
                    readInterleaved();
                } else {
                    readRequest(b);
                }
            }
        } catch (IOException e) {
            Log.w(TAG, "连接结束：" + e.getMessage());
        } finally {
            closeAll();
        }
    }

    /* ---------------- 交织帧 ---------------- */

    private void readInterleaved() throws IOException {
        int channel = in.read();
        int hi = in.read();
        int lo = in.read();
        if (channel < 0 || hi < 0 || lo < 0) {
            throw new IOException("交织帧头不完整");
        }
        int len = (hi << 8) | lo;
        byte[] payload = new byte[len];
        readFully(payload);
        if (channel == videoChannel) {
            RtpStream rtp = RtpStream.parse(payload, payload.length);
            if (rtp != null && rtp.payloadType == RtpStream.PT_H264) {
                byte[] nal = h264.feed(rtp);
                if (nal != null) {
                    receiver.videoNal(nal);
                }
            }
        }
    }

    /* ---------------- 文本请求 ---------------- */

    private void readRequest(int firstByte) throws IOException {
        String requestLine = readLine(firstByte);
        if (requestLine == null || requestLine.trim().isEmpty()) {
            return;
        }
        Map<String, String> headers = new HashMap<>();
        String line;
        while ((line = readLine(-1)) != null && !line.isEmpty()) {
            int idx = line.indexOf(':');
            if (idx > 0) {
                headers.put(line.substring(0, idx).trim().toLowerCase(Locale.US),
                        line.substring(idx + 1).trim());
            }
        }
        int contentLength = 0;
        String cl = headers.get("content-length");
        if (cl != null) {
            try {
                contentLength = Integer.parseInt(cl.trim());
            } catch (NumberFormatException ignored) {
            }
        }
        byte[] body = null;
        if (contentLength > 0) {
            body = new byte[contentLength];
            readFully(body);
        }
        String[] parts = requestLine.split(" ");
        String method = parts.length > 0 ? parts[0] : "";
        String uri = parts.length > 1 ? parts[1] : "";
        handle(method, uri, headers, body);
    }

    private void handle(String method, String uri, Map<String, String> headers, byte[] body) throws IOException {
        switch (method) {
            case "OPTIONS":
                Map<String, String> h = new HashMap<>();
                h.put("Public", "ANNOUNCE, SETUP, RECORD, PAUSE, FLUSH, TEARDOWN, OPTIONS, "
                        + "GET_PARAMETER, SET_PARAMETER, POST, GET");
                respond(200, "OK", h, null);
                break;

            case "GET":
                if (uri.contains("/info")) {
                    String plist = InfoPlist.build(receiver.deviceId(), receiver.deviceName(), null, "AppleTV3,2");
                    Map<String, String> ih = new HashMap<>();
                    ih.put("Content-Type", "text/x-apple-plist+xml");
                    respond(200, "OK", ih, InfoPlist.bytes(plist));
                    receiver.log("iPhone 询问 /info，已回报能力表");
                } else {
                    respond(200, "OK", null, null);
                }
                break;

            case "POST":
                if (uri.contains("/fp-setup")) {
                    handleFpSetup(body);
                } else if (uri.contains("/pair-setup") || uri.contains("/pair-verify")) {
                    receiver.log("收到 " + uri.substring(uri.lastIndexOf('/')) + "（配对握手）");
                    respond(200, "OK", null, new byte[0]);
                } else if (uri.contains("/feedback")) {
                    respond(200, "OK", null, null);
                } else {
                    respond(200, "OK", null, null);
                }
                break;

            case "ANNOUNCE":
                String sdp = body == null ? "" : new String(body);
                receiver.log("ANNOUNCE：" + (sdp.length() > 400 ? sdp.substring(0, 400) + "…" : sdp));
                receiver.state("iPhone announce 了音视频流");
                respond(200, "OK", null, null);
                break;

            case "SETUP":
                handleSetup(headers);
                break;

            case "RECORD":
                receiver.state("CarPlay 流已开始");
                receiver.log("RECORD：开始收流");
                respond(200, "OK", null, null);
                break;

            case "TEARDOWN":
                receiver.log("TEARDOWN：会话结束");
                respond(200, "OK", null, null);
                closeAll();
                break;

            case "SET_PARAMETER":
                String kind = headers.get("content-type");
                receiver.log("SET_PARAMETER" + (kind == null ? "" : " (" + kind + ")"));
                respond(200, "OK", null, null);
                break;

            case "GET_PARAMETER":
            case "FLUSH":
            case "PAUSE":
                respond(200, "OK", null, null);
                break;

            default:
                Log.w(TAG, "未处理的方法 " + method);
                respond(200, "OK", null, null);
                break;
        }
    }

    private void handleFpSetup(byte[] body) throws IOException {
        int len = body == null ? 0 : body.length;
        receiver.log("fp-setup：FairPlay 握手，收到 " + len + " 字节");
        if (!receiver.mfi().available) {
            receiver.log("没有 MFi 认证材料 —— FairPlay 无法完成，iPhone 会在此中止");
            receiver.state("缺认证材料：直连卡在 FairPlay");
        } else {
            receiver.log("有认证材料，但 FairPlay 的密钥协商算法尚未接入（待移植）");
            receiver.state("认证材料已就位，FairPlay 算法未接入");
        }
        // 标准应答前 8 字节是 16 字节的头，后面跟数据；这里返回占位，让日志清楚地停在失败点
        byte[] reply = new byte[16 + 32];
        reply[0] = 0x46;
        reply[1] = 0x50;
        reply[2] = 0x4c;
        reply[3] = 0x59;
        Map<String, String> h = new HashMap<>();
        h.put("Content-Type", "application/octet-stream");
        respond(200, "OK", h, reply);
    }

    private void handleSetup(Map<String, String> headers) throws IOException {
        String transport = headers.get("transport");
        if (transport == null) {
            transport = "";
        }
        if (transport.contains("interleaved=")) {
            videoOverTcp = true;
            String after = transport.substring(transport.indexOf("interleaved=") + 12);
            int end = after.indexOf(';');
            if (end > 0) {
                after = after.substring(0, end);
            }
            try {
                videoChannel = Integer.parseInt(after.split("-")[0].trim());
            } catch (Exception e) {
                videoChannel = 0;
            }
            Map<String, String> h = new HashMap<>();
            h.put("Transport", "RTP/AVP/TCP;unicast;mode=record;interleaved="
                    + videoChannel + "-" + (videoChannel + 1));
            h.put("Session", "1");
            respond(200, "OK", h, null);
            receiver.log("SETUP：视频走 TCP 交织，通道 " + videoChannel);
        } else {
            startUdp();
            Map<String, String> h = new HashMap<>();
            h.put("Transport", "RTP/AVP/UDP;unicast;mode=record;server_port=" + udp.getLocalPort()
                    + ";control_port=" + udp.getLocalPort()
                    + ";timing_port=" + udp.getLocalPort());
            h.put("Session", "1");
            respond(200, "OK", h, null);
            receiver.log("SETUP：音视频走 UDP :" + udp.getLocalPort());
        }
    }

    private void startUdp() {
        if (udp != null) {
            return;
        }
        try {
            udp = new DatagramSocket(0);
            udpThread = new Thread(() -> {
                byte[] buf = new byte[65535];
                DatagramPacket packet = new DatagramPacket(buf, buf.length);
                while (alive && udp != null && !udp.isClosed()) {
                    try {
                        udp.receive(packet);
                        RtpStream rtp = RtpStream.parse(packet.getData(), packet.getLength());
                        if (rtp == null) {
                            continue;
                        }
                        if (rtp.payloadType == RtpStream.PT_H264) {
                            byte[] nal = h264.feed(rtp);
                            if (nal != null) {
                                receiver.videoNal(nal);
                            }
                        }
                    } catch (IOException e) {
                        return;
                    }
                }
            }, "ffcar-rtp-udp");
            udpThread.start();
        } catch (Exception e) {
            receiver.log("UDP 绑定失败：" + e.getMessage());
        }
    }

    /* ---------------- IO 工具 ---------------- */

    private void respond(int code, String reason, Map<String, String> headers, byte[] body) throws IOException {
        StringBuilder sb = new StringBuilder();
        sb.append("RTSP/1.0 ").append(code).append(' ').append(reason).append("\r\n");
        sb.append("Server: AirTunes/220.68\r\n");
        if (headers != null) {
            for (Map.Entry<String, String> e : headers.entrySet()) {
                sb.append(e.getKey()).append(": ").append(e.getValue()).append("\r\n");
            }
        }
        if (body != null) {
            sb.append("Content-Length: ").append(body.length).append("\r\n");
        }
        sb.append("\r\n");
        out.write(sb.toString().getBytes("UTF-8"));
        if (body != null) {
            out.write(body);
        }
        out.flush();
    }

    private String readLine(int firstByte) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        int b = firstByte;
        while (true) {
            if (b < 0) {
                b = in.read();
                if (b < 0) {
                    return buf.size() == 0 ? null : buf.toString("UTF-8");
                }
            }
            if (b == '\n') {
                break;
            }
            if (b != '\r') {
                buf.write(b);
            }
            b = -1;
        }
        return buf.toString("UTF-8");
    }

    private void readFully(byte[] dst) throws IOException {
        int off = 0;
        while (off < dst.length) {
            int n = in.read(dst, off, dst.length - off);
            if (n < 0) {
                throw new IOException("连接提前关闭");
            }
            off += n;
        }
    }

    private void closeAll() {
        alive = false;
        if (udp != null) {
            udp.close();
            udp = null;
        }
        try {
            socket.close();
        } catch (IOException ignored) {
        }
    }
}
