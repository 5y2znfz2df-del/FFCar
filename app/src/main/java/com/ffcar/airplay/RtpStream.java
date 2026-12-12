package com.ffcar.airplay;

/** RTP 拆包：视频走 H.264 负载（单 NAL / STAP-A / FU-A），音频原样交出去。 */
public final class RtpStream {

    public static final int PT_H264 = 96;

    public int payloadType;
    public int sequence;
    public long timestamp;
    public int ssrc;
    public byte[] payload = new byte[0];
    public boolean marker;

    public static RtpStream parse(byte[] buf, int len) {
        if (len < 12) {
            return null;
        }
        RtpStream r = new RtpStream();
        r.payloadType = buf[1] & 0x7f;
        r.marker = (buf[1] & 0x80) != 0;
        r.sequence = ((buf[2] & 0xff) << 8) | (buf[3] & 0xff);
        r.timestamp = ((long) (buf[4] & 0xff) << 24) | ((buf[5] & 0xff) << 16)
                | ((buf[6] & 0xff) << 8) | (buf[7] & 0xff);
        r.ssrc = ((buf[8] & 0xff) << 24) | ((buf[9] & 0xff) << 16)
                | ((buf[10] & 0xff) << 8) | (buf[11] & 0xff);
        int offset = 12;
        int csrcCount = buf[0] & 0x0f;
        offset += csrcCount * 4;
        if (offset + 4 <= len && (buf[0] & 0x10) != 0) { // 扩展头
            int extLen = ((buf[offset + 2] & 0xff) << 8) | (buf[offset + 3] & 0xff);
            offset += 4 + extLen * 4;
        }
        if (offset >= len) {
            r.payload = new byte[0];
            return r;
        }
        r.payload = new byte[len - offset];
        System.arraycopy(buf, offset, r.payload, 0, r.payload.length);
        return r;
    }

    /**
     * H.264 RTP → Annex-B 访问单元。
     * FU-A 的分片要跨包重组，重组完成前返回 null。
     */
    public static final class H264 {

        private byte[] fuBuffer;
        private final int[] fuHeader = new int[2];

        public byte[] feed(RtpStream rtp) {
            byte[] p = rtp.payload;
            if (p == null || p.length < 1) {
                return null;
            }
            int nalType = p[0] & 0x1f;
            if (nalType >= 1 && nalType <= 23) {
                return annexB(p, 0, p.length);
            }
            if (nalType == 24) { // STAP-A
                byte[] out = new byte[0];
                int i = 1;
                while (i + 2 <= p.length) {
                    int size = ((p[i] & 0xff) << 8) | (p[i + 1] & 0xff);
                    i += 2;
                    if (i + size > p.length) {
                        break;
                    }
                    out = concat(out, annexB(p, i, size));
                    i += size;
                }
                return out.length == 0 ? null : out;
            }
            if (nalType == 28) { // FU-A
                if (p.length < 3) {
                    return null;
                }
                boolean start = (p[1] & 0x80) != 0;
                boolean end = (p[1] & 0x40) != 0;
                int origNalType = p[1] & 0x1f;
                byte header = (byte) ((p[0] & 0xe0) | origNalType);
                if (start) {
                    fuHeader[0] = header & 0xff;
                    fuBuffer = new byte[p.length - 2 + 1];
                    fuBuffer[0] = header;
                    System.arraycopy(p, 2, fuBuffer, 1, p.length - 2);
                } else if (fuBuffer != null) {
                    byte[] merged = new byte[fuBuffer.length + p.length - 2];
                    System.arraycopy(fuBuffer, 0, merged, 0, fuBuffer.length);
                    System.arraycopy(p, 2, merged, fuBuffer.length, p.length - 2);
                    fuBuffer = merged;
                }
                if (end && fuBuffer != null) {
                    byte[] nal = fuBuffer;
                    fuBuffer = null;
                    return annexB(nal, 0, nal.length);
                }
            }
            return null;
        }

        private static byte[] annexB(byte[] src, int offset, int length) {
            byte[] out = new byte[length + 4];
            out[2] = 0;
            out[3] = 1;
            System.arraycopy(src, offset, out, 4, length);
            return out;
        }

        private static byte[] concat(byte[] a, byte[] b) {
            byte[] out = new byte[a.length + b.length];
            System.arraycopy(a, 0, out, 0, a.length);
            System.arraycopy(b, 0, out, a.length, b.length);
            return out;
        }
    }
}
