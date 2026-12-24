package info.avicia.avoutils.core.util;

import java.net.ConnectException;
import java.util.concurrent.CompletionException;

/** Tells the player in a few words why a request failed. */
public final class ErrorText {

    private ErrorText() {
    }

    public static String of(Throwable error) {
        Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
        if (cause instanceof ConnectException) {
            return "no connection to the server"; // these mostly come without a message
        }
        return cause.getMessage() != null ? cause.getMessage() : cause.getClass().getSimpleName();
    }
}
