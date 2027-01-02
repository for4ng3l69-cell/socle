package app.socle;

import java.net.Socket;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509ExtendedTrustManager;

/**
 * Accepte aussi les autorités installées dans Windows : sans elles, un antivirus qui
 * inspecte les connexions bloquerait tous les téléchargements.
 */
final class Trust extends X509ExtendedTrustManager {
    private final X509ExtendedTrustManager java, windows;

    private Trust(X509ExtendedTrustManager java, X509ExtendedTrustManager windows) {
        this.java = java;
        this.windows = windows;
    }

    static void install() {
        if (!System.getProperty("os.name").startsWith("Windows")) return;
        try {
            KeyStore ks = KeyStore.getInstance("Windows-ROOT");
            ks.load(null, null);
            SSLContext s = SSLContext.getInstance("TLS");
            s.init(null, new TrustManager[]{new Trust(of(null), of(ks))}, null);
            HttpsURLConnection.setDefaultSSLSocketFactory(s.getSocketFactory());
        } catch (GeneralSecurityException | java.io.IOException e) {
            System.err.println("Socle: " + e); // Les autorités de Java suffisent dans la plupart des cas.
        }
    }

    private static X509ExtendedTrustManager of(KeyStore ks) throws GeneralSecurityException {
        TrustManagerFactory f = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        f.init(ks);
        for (TrustManager m : f.getTrustManagers()) if (m instanceof X509ExtendedTrustManager) return (X509ExtendedTrustManager) m;
        throw new GeneralSecurityException("no trust manager");
    }

    private interface Check { void by(X509ExtendedTrustManager m) throws CertificateException; }

    private void either(Check c) throws CertificateException {
        try {
            c.by(java);
        } catch (CertificateException e) {
            c.by(windows);
        }
    }

    @Override public void checkServerTrusted(X509Certificate[] c, String a) throws CertificateException { either(m -> m.checkServerTrusted(c, a)); }
    @Override public void checkServerTrusted(X509Certificate[] c, String a, Socket s) throws CertificateException { either(m -> m.checkServerTrusted(c, a, s)); }
    @Override public void checkServerTrusted(X509Certificate[] c, String a, SSLEngine s) throws CertificateException { either(m -> m.checkServerTrusted(c, a, s)); }
    @Override public void checkClientTrusted(X509Certificate[] c, String a) throws CertificateException { java.checkClientTrusted(c, a); }
    @Override public void checkClientTrusted(X509Certificate[] c, String a, Socket s) throws CertificateException { java.checkClientTrusted(c, a, s); }
    @Override public void checkClientTrusted(X509Certificate[] c, String a, SSLEngine s) throws CertificateException { java.checkClientTrusted(c, a, s); }
    @Override public X509Certificate[] getAcceptedIssuers() { return java.getAcceptedIssuers(); }
}
