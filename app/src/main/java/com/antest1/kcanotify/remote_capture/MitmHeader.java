package com.antest1.kcanotify.remote_capture;

/* The header of a message from the mitm addon, in either format:
 *   format 1 (addon 1.1 and older): "timestamp:port:msg_type:msg_length"
 *   format 2 (addon 1.2):           "timestamp:ipver:ipproto:port:msg_type:msg_length"
 * The format is told by the number of fields, so that both addon versions work.
 */
public final class MitmHeader {
    public final long tstamp;
    public final int port;
    public final String msgType;
    public final int length;

    private MitmHeader(long tstamp, int port, String msgType, int length) {
        this.tstamp = tstamp;
        this.port = port;
        this.msgType = msgType;
        this.length = length;
    }

    // throws IllegalArgumentException (incl. NumberFormatException) on a malformed header
    public static MitmHeader parse(String header) {
        String[] f = header.split(":", -1);
        switch (f.length) {
            case 4:
                return new MitmHeader(Long.parseLong(f[0]), Integer.parseInt(f[1]), f[2], Integer.parseInt(f[3]));
            case 6:
                // ipver and ipproto (f[1], f[2]) are not used yet
                return new MitmHeader(Long.parseLong(f[0]), Integer.parseInt(f[3]), f[4], Integer.parseInt(f[5]));
            default:
                throw new IllegalArgumentException("unexpected number of header fields: " + f.length);
        }
    }
}
