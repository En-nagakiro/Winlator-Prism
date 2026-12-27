package com.winlator.cmod.core;

import android.app.Application;
import android.content.Intent;
import android.net.Uri;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class WineRequestHandlerTest {

    @Test
    public void bindsServerSocketToLoopbackOnly() throws Exception {
        try (ServerSocket server = WineRequestHandler.createBoundServerSocket(0)) {
            assertTrue(server.isBound());
            InetAddress address = server.getInetAddress();
            assertEquals(InetAddress.getLoopbackAddress(), address);
            assertTrue(address.isLoopbackAddress());
            assertFalse(address.isAnyLocalAddress());
            assertTrue(server.getLocalPort() > 0);

            try (Socket client = new Socket(address, server.getLocalPort())) {
                assertTrue(client.isConnected());
            }
        }
    }

    @Test
    public void startStopImmediatelyReleasesPortAndJoinsExecutor() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        int port;
        try (ServerSocket probe = new ServerSocket()) {
            probe.setReuseAddress(true);
            probe.bind(new java.net.InetSocketAddress(InetAddress.getLoopbackAddress(), 0));
            port = probe.getLocalPort();
        }
        WineRequestHandler handler = new WineRequestHandler(app, port);
        for (int i = 0; i < 3; i++) {
            handler.start();
            ServerSocket bound = org.robolectric.util.ReflectionHelpers.getField(handler, "serverSocket");
            assertNotNull("start() must bind synchronously before returning", bound);
            assertTrue(bound.isBound());
            handler.stop();
            assertNull(org.robolectric.util.ReflectionHelpers.getField(handler, "serverSocket"));
            assertNull(org.robolectric.util.ReflectionHelpers.getField(handler, "executor"));
            try (ServerSocket rebound = WineRequestHandler.createBoundServerSocket(port)) {
                assertTrue("stop() must release port immediately for the next session", rebound.isBound());
            }
        }
    }

    @Test
    public void allowsOnlyHttpAndHttpsUrls() {
        assertTrue(WineRequestHandler.isAllowedOpenUrl("http://example.com"));
        assertTrue(WineRequestHandler.isAllowedOpenUrl("https://example.com/path?q=1#frag"));
        assertTrue(WineRequestHandler.isAllowedOpenUrl("HTTP://Example.COM/Path"));
        assertTrue(WineRequestHandler.isAllowedOpenUrl("  HtTpS://example.com/a  "));
    }

    @Test
    public void rejectsNonHttpSchemesAndMalformedUrls() {
        String[] rejected = {
                null,
                "",
                "   ",
                "file:///etc/passwd",
                "content://com.example.provider/secret",
                "intent://example.com#Intent;scheme=https;end",
                "javascript:alert(1)",
                "market://details?id=com.example",
                "ftp://example.com/file",
                "mailto:user@example.com",
                "//example.com/path",
                "http:",
                "https:",
                "http://",
                "https://",
                "http:///path",
                "https:///path",
                "http://exa mple.com",
                "http://example.com/a\nb",
                "not a url"
        };
        for (String url : rejected) {
            assertFalse("Expected URL to be rejected: " + url, WineRequestHandler.isAllowedOpenUrl(url));
        }
    }

    @Test
    public void openUrlRequestRejectsDisallowedSchemeWithoutStartingActivity() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        WineRequestHandler handler = new WineRequestHandler(app);

        handler.handleRequest(payloadInput("file:///etc/passwd"), new DataOutputStream(new ByteArrayOutputStream()), 1);

        assertNull(shadowOf(app).getNextStartedActivity());
    }

    @Test
    public void openUrlRequestKeepsWireFormatAndStartsViewIntentForHttps() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        WineRequestHandler handler = new WineRequestHandler(app);
        String url = "https://example.com/path?q=1";

        handler.handleRequest(payloadInput(url), new DataOutputStream(new ByteArrayOutputStream()), 1);

        Intent started = shadowOf(app).getNextStartedActivity();
        assertNotNull(started);
        assertEquals(Intent.ACTION_VIEW, started.getAction());
        assertEquals(Uri.parse(url), started.getData());
        assertTrue((started.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);
    }

    private static DataInputStream payloadInput(String url) throws Exception {
        byte[] bytes = url.getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(buffer)) {
            out.writeInt(bytes.length);
            out.write(bytes);
        }
        return new DataInputStream(new ByteArrayInputStream(buffer.toByteArray()));
    }
}
