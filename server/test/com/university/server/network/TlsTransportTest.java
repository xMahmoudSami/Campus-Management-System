package com.university.server.network;

import com.university.server.service.AuthService;
import com.university.shared.protocol.ActionType;
import com.university.shared.protocol.ProtocolCodec;
import com.university.shared.protocol.Request;
import com.university.shared.protocol.Response;
import com.university.shared.protocol.TlsConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLHandshakeException;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLSocket;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.*;

class TlsTransportTest {
    @TempDir
    Path tempDir;

    @Test
    void tlsServerAndTrustedClientExchangeRequestsAndRejectUntrusted(@TempDir Path otherDir) throws Exception {
        char[] pass = "test-store-pass".toCharArray();
        Path serverKeystore = tempDir.resolve("server.p12");
        Path serverCert = tempDir.resolve("server.cer");
        Path trustedClientStore = tempDir.resolve("client-trust.p12");
        generateKeyPairAndTruststore(serverKeystore, serverCert, trustedClientStore, "test-store-pass");

        Path wrongKeystore = otherDir.resolve("wrong.p12");
        Path wrongCert = otherDir.resolve("wrong.cer");
        Path untrustedClientStore = otherDir.resolve("wrong-trust.p12");
        generateKeyPairAndTruststore(wrongKeystore, wrongCert, untrustedClientStore, "test-store-pass");

        SSLContext serverCtx = TlsConfig.buildServerContext(serverKeystore, pass.clone(), pass.clone());
        SSLContext trustedCtx = TlsConfig.buildClientContext(trustedClientStore, pass.clone());
        SSLContext untrustedCtx = TlsConfig.buildClientContext(untrustedClientStore, pass.clone());

        ExecutorService pool = Executors.newFixedThreadPool(4);
        AuthService auth = new AuthService();

        try (SSLServerSocket server = (SSLServerSocket) serverCtx.getServerSocketFactory().createServerSocket(0)) {
            server.setEnabledProtocols(TlsConfig.enabledProtocols(serverCtx));
            int port = server.getLocalPort();

            Thread acceptLoop = new Thread(() -> {
                while (!server.isClosed()) {
                    try {
                        var client = server.accept();
                        pool.execute(new ClientHandler(client, auth));
                    } catch (IOException ignored) {
                        break;
                    }
                }
            }, "tls-test-accept");
            acceptLoop.setDaemon(true);
            acceptLoop.start();

            // 1. Two simultaneous trusted TLS clients connect and exchange protocol frames.
            try (SSLSocket c1 = connectClient(trustedCtx, "127.0.0.1", port);
                 SSLSocket c2 = connectClient(trustedCtx, "127.0.0.1", port)) {
                String protocol = c1.getSession().getProtocol();
                assertTrue(protocol.equals("TLSv1.3") || protocol.equals("TLSv1.2"), "Unexpected protocol: " + protocol);

                Response r1 = send(c1, new Request(ActionType.GET_COURSES, 0, null, Map.of()));
                assertFalse(r1.success());
                assertTrue(r1.message().contains("Session expired"));

                Response r2 = send(c2, new Request(ActionType.LOGOUT, 0, "none", Map.of()));
                assertTrue(r2.success());
            }

            // 2. Untrusted client certificate is rejected during TLS handshake.
            SSLHandshakeException handshakeErr = assertThrows(SSLHandshakeException.class, () -> {
                try (SSLSocket badClient = connectClient(untrustedCtx, "127.0.0.1", port)) {
                    fail("Expected untrusted certificate rejection, got " + badClient.getSession().getProtocol());
                }
            });
            assertNotNull(handshakeErr.getMessage());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void tlsConfigFailsClosedWhenKeystoreMissing() {
        Path missing = tempDir.resolve("does-not-exist.p12");
        IOException serverErr = assertThrows(IOException.class, () -> TlsConfig.buildServerContext(missing, "pass".toCharArray(), "pass".toCharArray()));
        IOException clientErr = assertThrows(IOException.class, () -> TlsConfig.buildClientContext(missing, "pass".toCharArray()));
        assertTrue(serverErr.getMessage().contains("not found"));
        assertTrue(clientErr.getMessage().contains("not found"));
    }

    private static SSLSocket connectClient(SSLContext ctx, String host, int port) throws IOException {
        SSLSocket socket = (SSLSocket) ctx.getSocketFactory().createSocket();
        SSLParameters params = socket.getSSLParameters();
        params.setEndpointIdentificationAlgorithm("HTTPS");
        params.setProtocols(TlsConfig.enabledProtocols(ctx));
        socket.setSSLParameters(params);
        socket.connect(new InetSocketAddress(host, port), 3000);
        socket.setSoTimeout(5000);
        socket.startHandshake();
        return socket;
    }

    private static Response send(SSLSocket socket, Request request) throws IOException {
        DataOutputStream out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
        DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
        ProtocolCodec.write(out, request);
        return ProtocolCodec.read(in, Response.class);
    }

    private static void generateKeyPairAndTruststore(Path keystore, Path cert, Path truststore, String password)
            throws Exception {
        String keytool = Path.of(System.getProperty("java.home"), "bin", "keytool").toString();
        runKeytool(List.of(
                keytool, "-genkeypair", "-alias", "campus-server",
                "-keyalg", "RSA", "-keysize", "2048", "-validity", "30",
                "-storetype", "PKCS12", "-keystore", keystore.toString(),
                "-storepass", password, "-keypass", password,
                "-dname", "CN=localhost, O=University, C=US",
                "-ext", "SAN=dns:localhost,ip:127.0.0.1"
        ));
        runKeytool(List.of(
                keytool, "-exportcert", "-alias", "campus-server",
                "-keystore", keystore.toString(), "-storepass", password,
                "-rfc", "-file", cert.toString()
        ));
        runKeytool(List.of(
                keytool, "-importcert", "-noprompt", "-alias", "campus-server",
                "-file", cert.toString(), "-storetype", "PKCS12",
                "-keystore", truststore.toString(), "-storepass", password
        ));
    }

    private static void runKeytool(List<String> command) throws Exception {
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes());
        int exit = process.waitFor();
        if (exit != 0) {
            throw new IllegalStateException("keytool failed (" + exit + "): " + output);
        }
    }
}
