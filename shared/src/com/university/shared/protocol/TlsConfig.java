package com.university.shared.protocol;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManagerFactory;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;

/**
 * Configures TLS 1.3 / 1.2 for the TCP server and JavaFX client using standard JSSE APIs.
 * Fails closed when keystore/truststore configuration is missing or invalid.
 */
public final class TlsConfig {
    private static final List<String> PREFERRED_PROTOCOLS = List.of("TLSv1.3", "TLSv1.2");

    private TlsConfig() {}

    // Create server SSLServerSocket bound to port using configured keystore
    public static SSLServerSocket createServerSocket(int port) throws IOException {
        Properties props = loadPropertiesFile();
        String keystorePath = requireSetting("university.tls.keystore", "UNIVERSITY_TLS_KEYSTORE", "tls.keystore", props);
        String keystorePass = requireSetting("university.tls.keystore.password", "UNIVERSITY_TLS_KEYSTORE_PASSWORD", "tls.keystore.password", props);
        String keyPass = resolve("university.tls.key.password", "UNIVERSITY_TLS_KEY_PASSWORD", "tls.key.password", props, keystorePass);

        SSLContext context = buildServerContext(Path.of(keystorePath), keystorePass.toCharArray(), keyPass.toCharArray());
        SSLServerSocket serverSocket = (SSLServerSocket) context.getServerSocketFactory().createServerSocket(port);
        serverSocket.setEnabledProtocols(enabledProtocols(context));
        return serverSocket;
    }

    // Create client SSLSocket with HTTPS hostname verification and TLS 1.3/1.2
    public static SSLSocket createClientSocket() throws IOException {
        Properties props = loadPropertiesFile();
        String truststorePath = requireSetting("university.tls.truststore", "UNIVERSITY_TLS_TRUSTSTORE", "tls.truststore", props);
        String truststorePass = requireSetting("university.tls.truststore.password", "UNIVERSITY_TLS_TRUSTSTORE_PASSWORD", "tls.truststore.password", props);

        SSLContext context = buildClientContext(Path.of(truststorePath), truststorePass.toCharArray());
        SSLSocket socket = (SSLSocket) context.getSocketFactory().createSocket();

        SSLParameters params = socket.getSSLParameters();
        params.setEndpointIdentificationAlgorithm("HTTPS");
        params.setProtocols(enabledProtocols(context));
        socket.setSSLParameters(params);
        return socket;
    }

    // Build server SSLContext from PKCS12 keystore and wipe password arrays
    public static SSLContext buildServerContext(Path keystorePath, char[] storePassword, char[] keyPassword)
            throws IOException {
        try {
            KeyStore keyStore = loadKeyStore(keystorePath, storePassword, "server keystore");
            KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            kmf.init(keyStore, keyPassword);
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(kmf.getKeyManagers(), null, null);
            return context;
        } catch (GeneralSecurityException e) {
            throw new IOException("Unable to initialize TLS server context: " + e.getMessage(), e);
        } finally {
            Arrays.fill(storePassword, '\0');
            Arrays.fill(keyPassword, '\0');
        }
    }

    // Build client SSLContext from PKCS12 truststore and wipe password array
    public static SSLContext buildClientContext(Path truststorePath, char[] truststorePassword)
            throws IOException {
        try {
            KeyStore trustStore = loadKeyStore(truststorePath, truststorePassword, "client truststore");
            TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            tmf.init(trustStore);
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(null, tmf.getTrustManagers(), null);
            return context;
        } catch (GeneralSecurityException e) {
            throw new IOException("Unable to initialize TLS client context: " + e.getMessage(), e);
        } finally {
            Arrays.fill(truststorePassword, '\0');
        }
    }

    // Filter runtime-supported protocols down to TLS 1.3 / 1.2
    public static String[] enabledProtocols(SSLContext context) throws IOException {
        List<String> supported = List.of(context.getSupportedSSLParameters().getProtocols());
        List<String> selected = new ArrayList<>();
        for (String protocol : PREFERRED_PROTOCOLS) {
            if (supported.contains(protocol)) {
                selected.add(protocol);
            }
        }
        if (selected.isEmpty()) {
            throw new IOException("No secure TLS protocol (TLSv1.3 or TLSv1.2) is supported by this runtime.");
        }
        return selected.toArray(String[]::new);
    }

    private static KeyStore loadKeyStore(Path path, char[] password, String label)
            throws IOException, GeneralSecurityException {
        if (!Files.isRegularFile(path)) {
            throw new IOException("TLS " + label + " file not found: " + path);
        }
        KeyStore ks = KeyStore.getInstance("PKCS12");
        try (InputStream in = Files.newInputStream(path)) {
            ks.load(in, password);
        }
        return ks;
    }

    private static String requireSetting(
            String sysProp,
            String envKey,
            String fileKey,
            Properties props
    ) throws IOException {
        String value = resolve(sysProp, envKey, fileKey, props, null);
        if (value == null || value.isBlank()) {
            throw new IOException(
                    "Missing required TLS setting '" + fileKey + "' (or env " + envKey + "). Plaintext fallback is disabled."
            );
        }
        return value;
    }

    private static String resolve(
            String sysProp,
            String envKey,
            String fileKey,
            Properties props,
            String fallback
    ) {
        String sysVal = System.getProperty(sysProp);
        if (sysVal != null && !sysVal.isBlank()) {
            return sysVal.trim();
        }
        String envVal = System.getenv(envKey);
        if (envVal != null && !envVal.isBlank()) {
            return envVal.trim();
        }
        String fileVal = props.getProperty(fileKey);
        if (fileVal != null && !fileVal.isBlank()) {
            return fileVal.trim();
        }
        return fallback;
    }

    private static Properties loadPropertiesFile() {
        Properties props = new Properties();
        for (Path candidate : List.of(
                Path.of("application.properties"),
                Path.of("server", "application.properties"),
                Path.of("client", "application.properties"))) {
            if (Files.isRegularFile(candidate)) {
                try (InputStream in = Files.newInputStream(candidate)) {
                    props.load(in);
                    return props;
                } catch (IOException ignored) {
                    // Fail closed later if required settings are missing.
                }
            }
        }
        return props;
    }
}
