package androidx.media3.common;
public class PlaybackException extends Exception {
 public int errorCode;
 public static final int ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE=2008,
 ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT=2002, ERROR_CODE_PARSING_CONTAINER_MALFORMED=3001;
}
