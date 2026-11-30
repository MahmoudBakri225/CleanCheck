package com.cleancheck.ui.automation;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javafx.application.Platform;
import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

/** Starts JavaFX once for every UI automation class and closes it after the whole test run. */
final class JavaFxRuntimeExtension implements BeforeAllCallback {

    private static final ExtensionContext.Namespace NAMESPACE =
            ExtensionContext.Namespace.create(JavaFxRuntimeExtension.class);
    private static final Object LOCK = new Object();
    private static final String RUNTIME_KEY = "javafx-runtime";

    @Override
    public void beforeAll(ExtensionContext context) throws Exception {
        synchronized (LOCK) {
            ExtensionContext.Store store = context.getRoot().getStore(NAMESPACE);
            if (store.get(RUNTIME_KEY) != null) {
                return;
            }

            CountDownLatch started = new CountDownLatch(1);
            Platform.startup(() -> {
                Platform.setImplicitExit(false);
                started.countDown();
            });
            if (!started.await(15, TimeUnit.SECONDS)) {
                throw new IllegalStateException("JavaFX toolkit did not start within 15 seconds.");
            }
            store.put(RUNTIME_KEY, (ExtensionContext.Store.CloseableResource) Platform::exit);
        }
    }
}
