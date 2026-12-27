package com.winlator.cmod.midi;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.net.DatagramSocket;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.assertNull;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class MidiHandlerTest {

    @Test
    public void startStopRaceJoinsReceiverAndClosesExecutorWithoutUncaughtErrors() {
        AtomicReference<Throwable> uncaught = new AtomicReference<>();
        Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> uncaught.compareAndSet(null, error));
        MidiHandler handler = new MidiHandler();
        try {
            for (int i = 0; i < 5; i++) {
                handler.start();
                handler.stop();
            }
            assertNull("Midi receive stop race must not escape an uncaught exception", uncaught.get());
            ExecutorService executor = ReflectionHelpers.getField(handler, "receiveExecutor");
            assertNull("Midi receive executor must be cleared after stop", executor);
            DatagramSocket socket = ReflectionHelpers.getField(handler, "socket");
            assertNull("Midi socket must be cleared after stop", socket);
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(previous);
            handler.stop();
        }
    }
}
