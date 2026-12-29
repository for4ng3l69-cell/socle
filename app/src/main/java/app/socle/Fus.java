package app.socle;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;
import javax.net.ssl.SSLException;
import javax.xml.parsers.DocumentBuilderFactory;

/**
 * Client du serveur de mise à jour de Samsung (FUS, protocole « Smart »).
 * Protocole d'après topjohnwu/samloader-rs (Apache-2.0).
 */
final class Fus {
    static String api = "https://neofussvr.sslcs.cdngc.net";
    static String fota = "https://fota-cloud-dn.ospserver.net/firmware";
    static String cloud = "https://cloud-neofussvr.samsungmobile.com";
    private static final String AGENT = "SMART 2.0";
    private static final byte[] AUTH_KEY = {
            0x42, 0x2e, 0x73, 0x73, 0x36, 0x17, (byte) 0xae, 0x2b,
            0x19, (byte) 0x89, 0x40, (byte) 0xfd, 0x4e, 0x32, (byte) 0xb0, (byte) 0xa5};

    /** Aucune ROM pour ce couple modèle / région. */
    static final class NotFound extends IOException {
        NotFound() { super("not found"); }
    }

    static final class Info {
        String version, file, path, type, region;
        long size;
        byte[] key;

        String plainName() {
            return file.endsWith(".enc4") || file.endsWith(".enc2") ? file.substring(0, file.length() - 5) : file;
        }
    }

    private String nonce = "", signature = "";
    /** Samsung lie le jeton à un cookie de session. */
    private final Map<String, String> cookies = new LinkedHashMap<>();

    // ---- Recherche ----

    /** Samsung regroupe désormais les pays européens sous EUX pour les modèles récents. */
    private static final String EUROPE = " XEF BOG FTM SFR EUY EEC PHN LUX XEB AUT SWC ATO DBT BTU ITV PHE TPH"
            + " NEE XEO XEZ ORX XEH ROM BGL EUR SEB SEE ";

    /** Région de repli à essayer quand {@code region} n'a rien, ou null. */
    static String fallback(String region) {
        return EUROPE.contains(" " + region + " ") ? "EUX" : null;
    }

    static List<Release> history(String model, String region) throws IOException {
        List<Release> list = null;
        try {
            list = smartHistory(model, region);
        } catch (IOException ignored) {
            // Le second serveur tranche.
        }
        return list != null && !list.isEmpty() ? list : versionXml(model, region);
    }

    private static List<Release> smartHistory(String model, String region) throws IOException {
        String body = message("<CmdID>1</CmdID>" + data("ACCESS_MODE", "1")
                + data("BINARY_LOCAL_CODE", region) + data("BINARY_MODEL_NAME", model), "");
        HttpURLConnection c = Http.open(api + "/SmartHistory.do");
        c.setRequestProperty("Authorization", historyAuth(model));
        c.setRequestProperty("User-Agent", AGENT);
        return parseHistory(Http.post(c, body));
    }

    static List<Release> parseHistory(String xml) throws IOException {
        NodeList nodes = parse(xml).getElementsByTagName("BINARY_INFO");
        List<Release> all = new ArrayList<>();
        final Map<Release, Integer> seq = new HashMap<>();
        for (int i = 0; i < nodes.getLength(); i++) {
            Map<String, String> kv = values((Element) nodes.item(i));
            String v = kv.get("BINARY_SW_VERSION");
            if (v == null || "90".equals(kv.get("BINARY_INDEX"))) continue; // 90 : bêtas
            Release r = new Release();
            r.version = normalize(v);
            r.os = androidName(kv.get("BINARY_OS_NAME"));
            String date = kv.get("BINARY_OPEN_DATE");
            r.date = date != null && date.length() >= 10 ? date.substring(0, 10).replace('/', '-') : "";
            int s = 0;
            try { s = Integer.parseInt(String.valueOf(kv.get("BINARY_SEQUENCE"))); } catch (NumberFormatException ignored) { }
            seq.put(r, s);
            all.add(r);
        }
        Collections.sort(all, (a, b) -> {
            int d = Integer.compare(seq.get(b), seq.get(a));
            return d != 0 ? d : b.date.compareTo(a.date);
        });
        Map<String, Release> unique = new LinkedHashMap<>();
        for (Release r : all) if (!unique.containsKey(r.version)) unique.put(r.version, r);
        return new ArrayList<>(unique.values());
    }

    private static String androidName(String s) {
        if (s == null) return "";
        int a = s.indexOf("Android "), b = s.indexOf(')', Math.max(a, 0));
        return a < 0 ? "" : s.substring(a, b < 0 ? s.length() : b);
    }

    static List<Release> versionXml(String model, String region) throws IOException {
        HttpURLConnection c = Http.open(fota + "/" + region + "/" + model + "/version.xml");
        c.setRequestProperty("User-Agent", "Kies2.0_FUS");
        int code = c.getResponseCode();
        if (code == 403 || code == 404) {
            c.disconnect();
            throw new NotFound();
        }
        Document doc = parse(Http.text(c));
        List<Release> out = new ArrayList<>();
        NodeList latest = doc.getElementsByTagName("latest");
        String first = latest.getLength() == 0 ? "" : latest.item(0).getTextContent().trim();
        if (first.isEmpty()) throw new NotFound();
        Release r = new Release();
        r.version = normalize(first);
        String os = ((Element) latest.item(0)).getAttribute("o");
        r.os = os.isEmpty() ? "" : "Android " + os;
        out.add(r);
        NodeList up = doc.getElementsByTagName("upgrade");
        if (up.getLength() > 0) {
            NodeList vals = ((Element) up.item(0)).getElementsByTagName("value");
            for (int i = 0; i < vals.getLength(); i++) {
                Release p = new Release();
                p.version = normalize(vals.item(i).getTextContent().trim());
                if (!p.version.isEmpty() && !p.version.equals(r.version)) out.add(p);
            }
        }
        // La lettre d'année et de mois donne l'ordre réel des versions précédentes.
        Collections.sort(out.subList(1, out.size()), (a, b) -> b.buildOrder().compareTo(a.buildOrder()));
        return out;
    }

    // ---- Téléchargement ----

    Info inform(String model, String region, String version) throws IOException {
        if (nonce.isEmpty()) newNonce();
        String fw = normalize(version);
        String body = message("<CmdID>1</CmdID>" + data("ACCESS_MODE", "1") + data("BINARY_NATURE", "1")
                        + data("REQUEST_TYPE", "2") + data("LOGIC_CHECK", logicCheck(fw, nonce))
                        + data("BINARY_SW_VERSION", fw) + data("BINARY_LOCAL_CODE", region)
                        + data("BINARY_MODEL_NAME", model),
                "<Get><CmdID>2</CmdID><BINARY_SW_VERSION></BINARY_SW_VERSION></Get>");
        Document doc = parse(call("NF_SmartDownloadBinaryInform.do", body));
        checkStatus(doc);
        Map<String, String> kv = values(doc.getDocumentElement());
        Info i = new Info();
        i.version = first(kv, "BINARY_SW_VERSION", "LATEST_FW_VERSION");
        i.file = kv.get("BINARY_NAME");
        i.path = kv.get("MODEL_PATH");
        i.type = first(kv, "DEVICE_MODEL_TYPE");
        i.region = first(kv, "BINARY_LOCAL_CODE", "DEVICE_LOCAL_CODE");
        if (i.file == null || i.path == null) throw new NotFound();
        if (i.file.contains("/") || i.file.length() < 26) throw new IOException(T.t("Unexpected file name"));
        try {
            i.size = Long.parseLong(String.valueOf(kv.get("BINARY_BYTE_SIZE")));
        } catch (NumberFormatException e) {
            throw new IOException(T.t("Unreadable size"));
        }
        if (i.size <= 0 || i.size % 16 != 0) throw new IOException(T.t("Unexpected size"));
        String secret;
        if (i.file.endsWith(".enc2")) {
            secret = i.region + ":" + model + ":" + i.version;
        } else {
            String logic = first(kv, "LOGIC_VALUE_FACTORY", "LOGIC_VALUE_HOME");
            if (logic.isEmpty()) throw new IOException(T.t("Missing decryption key"));
            secret = logicCheck(i.version, logic);
        }
        i.key = md5(secret);
        return i;
    }

    void init(Info i) throws IOException {
        if (nonce.isEmpty()) newNonce();
        String part = i.file.substring(i.file.length() - 25, i.file.length() - 9);
        checkStatus(parse(call("NF_SmartDownloadBinaryInitForMass.do", message(
                data("BINARY_NAME", i.file) + data("BINARY_SW_VERSION", i.version)
                        + data("DEVICE_LOCAL_CODE", i.region) + data("DEVICE_MODEL_TYPE", i.type)
                        + data("LOGIC_CHECK", logicCheck(part, nonce)), ""))));
    }

    /** Ouvre le flux chiffré à partir de {@code offset} ; renouvelle le jeton s'il a expiré. */
    HttpURLConnection open(Info i, long offset) throws IOException {
        for (int attempt = 0; ; attempt++) {
            HttpURLConnection c = Http.open(cloud + "/NF_SmartDownloadBinaryForMass.do?file=" + i.path + i.file);
            c.setRequestProperty("Authorization", authHeader());
            c.setRequestProperty("User-Agent", AGENT);
            c.setRequestProperty("Accept-Encoding", "identity");
            if (offset > 0) c.setRequestProperty("Range", "bytes=" + offset + "-");
            int code;
            try {
                code = c.getResponseCode();
            } catch (SSLException e) {
                // Le client officiel de Samsung passe en HTTP : repli si le HTTPS est refusé.
                c.disconnect();
                if (!cloud.startsWith("https:")) throw e;
                cloud = "http:" + cloud.substring(6);
                attempt--;
                continue;
            }
            if (code == 206 || (code == 200 && offset == 0)) return c;
            c.disconnect();
            if (code != 401 || attempt > 0) throw new Http.Status(code);
            newNonce();
            init(i);
        }
    }

    private void newNonce() throws IOException {
        nonce = signature = "";
        call("NF_SmartDownloadGenerateNonce.do", "");
        if (nonce.isEmpty()) throw new IOException(T.t("Samsung didn't return a token"));
    }

    private String call(String path, String body) throws IOException {
        HttpURLConnection c = Http.open(api + "/" + path);
        c.setRequestProperty("Authorization", authHeader());
        c.setRequestProperty("User-Agent", AGENT);
        if (!cookies.isEmpty()) {
            StringBuilder jar = new StringBuilder();
            for (Map.Entry<String, String> e : cookies.entrySet()) {
                jar.append(jar.length() == 0 ? "" : "; ").append(e.getKey()).append('=').append(e.getValue());
            }
            c.setRequestProperty("Cookie", jar.toString());
        }
        String text = Http.post(c, body);
        for (Map.Entry<String, List<String>> h : c.getHeaderFields().entrySet()) {
            if (!"set-cookie".equalsIgnoreCase(h.getKey())) continue;
            for (String v : h.getValue()) {
                // Les cookies d'un autre domaine (CDN) ne nous concernent pas.
                if (v.toLowerCase(Locale.ROOT).contains("domain=")) continue;
                String pair = v.split(";", 2)[0];
                int eq = pair.indexOf('=');
                if (eq > 0) cookies.put(pair.substring(0, eq).trim(), pair.substring(eq + 1).trim());
            }
        }
        String n = c.getHeaderField("NONCE");
        if (n != null && !n.isEmpty()) {
            nonce = n;
            signature = sign(n);
        }
        return text;
    }

    private String authHeader() {
        return "FUS nonce=\"" + nonce + "\", signature=\"" + signature
                + "\", nc=\"\", type=\"\", realm=\"\", newauth=\"1\"";
    }

    // ---- Calculs ----

    static String sign(String nonce) {
        byte[] block = "0000000000000000".getBytes(StandardCharsets.US_ASCII);
        byte[] n = nonce.getBytes(StandardCharsets.UTF_8);
        System.arraycopy(n, 0, block, 0, Math.min(16, n.length));
        try {
            Cipher c = Cipher.getInstance("AES/ECB/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(AUTH_KEY, "AES"));
            return hex(c.doFinal(block));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String historyAuth(String model) {
        String chars = "abcdefghijklmnopqrstuvwxyz0123456789";
        SecureRandom rnd = new SecureRandom();
        StringBuilder n = new StringBuilder();
        for (int i = 0; i < 16; i++) n.append(chars.charAt(rnd.nextInt(chars.length())));
        String a = hex(md5("auth:" + n + ":00000001"));
        String b = hex(md5("interface:" + model.toUpperCase(Locale.ROOT)));
        return "FUS nonce=\"" + n + "\", signature=\"" + hex(md5(a + ":FUS:" + b))
                + "\", nc=\"00000001\", type=\"auth\", realm=\"interface\"";
    }

    static String logicCheck(String in, String nonce) {
        StringBuilder out = new StringBuilder();
        for (char c : nonce.toCharArray()) {
            int i = c & 0xf;
            out.append(i < in.length() ? in.charAt(i) : '.');
        }
        return out.toString();
    }

    static String normalize(String v) {
        String[] p = v.split("/", -1);
        if (p.length < 3) return v;
        if (p[2].isEmpty()) p[2] = p[0];
        String s = p[0] + "/" + p[1] + "/" + p[2];
        return s + "/" + (p.length > 3 ? p[3] : p[0]);
    }

    static byte[] md5(String s) {
        try {
            return MessageDigest.getInstance("MD5").digest(s.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    static String hex(byte[] b) {
        StringBuilder s = new StringBuilder(b.length * 2);
        for (byte x : b) s.append(String.format(Locale.ROOT, "%02x", x));
        return s.toString();
    }

    // ---- XML ----

    private static String data(String tag, String value) {
        String v = value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        return "<" + tag + "><Data>" + v + "</Data></" + tag + ">";
    }

    private static String message(String put, String get) {
        return "<FUSMsg><FUSHdr><ProtoVer>1.0</ProtoVer><SessionID>0</SessionID><MsgID>1</MsgID></FUSHdr>"
                + "<FUSBody><Put>" + put + "</Put>" + get + "</FUSBody></FUSMsg>";
    }

    private static Document parse(String xml) throws IOException {
        if (xml.contains("<!DOCTYPE")) throw new IOException(T.t("Unexpected response"));
        try {
            return DocumentBuilderFactory.newInstance().newDocumentBuilder()
                    .parse(new ByteArrayInputStream(xml.trim().getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IOException(T.t("Unreadable response"), e);
        }
    }

    private static void checkStatus(Document doc) throws IOException {
        NodeList s = doc.getElementsByTagName("Status");
        String code = s.getLength() == 0 ? "" : s.item(0).getTextContent().trim();
        if (!code.equals("200") && !code.equals("S00")) {
            throw new IOException(T.t("Samsung refused this version (code %s)", code.isEmpty() ? "?" : code));
        }
    }

    private static Map<String, String> values(Element root) {
        Map<String, String> kv = new HashMap<>();
        NodeList l = root.getElementsByTagName("Data");
        for (int i = 0; i < l.getLength(); i++) {
            Node n = l.item(i);
            String t = n.getTextContent().trim();
            if (!t.isEmpty()) kv.put(n.getParentNode().getNodeName(), t);
        }
        return kv;
    }

    private static String first(Map<String, String> kv, String... keys) {
        for (String k : keys) if (kv.get(k) != null) return kv.get(k);
        return "";
    }
}
