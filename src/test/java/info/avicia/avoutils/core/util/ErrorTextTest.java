package info.avicia.avoutils.core.util;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.ConnectException;
import java.util.concurrent.CompletionException;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ErrorTextTest {

    @Test
    void givesTheActualProblemInAFewWords() {
        assertEquals("HTTP 503", ErrorText.of(new CompletionException(new IOException("HTTP 503"))));
        assertEquals("HTTP 503", ErrorText.of(new IOException("HTTP 503")));
        assertEquals("no connection to the server", ErrorText.of(new CompletionException(new ConnectException())));
        assertEquals("IllegalStateException", ErrorText.of(new IllegalStateException()));
    }
}
