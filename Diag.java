// TRIANGLECRAFT-BUILD 1.2.1
package trianglecraft.client;

import java.util.concurrent.atomic.AtomicLong;

/** Compteurs de diagnostic, affiches par /trianglecraft info. */
public final class Diag {
    private Diag() {}

    public static final AtomicLong wrapped = new AtomicLong();       // modeles de blocs entoures
    public static final AtomicLong notFull = new AtomicLong();       // blocs non pleins (ignores)
    public static final AtomicLong emits = new AtomicLong();         // blocs rendus avec arrondi actif
    public static final AtomicLong bevelled = new AtomicLong();      // blocs ayant recu au moins un biseau
    public static final AtomicLong extraQuads = new AtomicLong();    // quads de biseau ajoutes
    public static final AtomicLong errors = new AtomicLong();
    public static volatile String lastError = null;
    public static volatile String fullCubeMethod = "non trouve";

    public static void error(Throwable t) {
        errors.incrementAndGet();
        if (lastError == null) lastError = String.valueOf(t);
    }
}
