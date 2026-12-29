package app.socle;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Images d'usine officielles, lues dans la page de Google une fois ses conditions acceptées par l'utilisateur. */
final class Pixel {
    static final String PAGE = "https://developers.google.com/android/images";
    private static final String MONTHS = "janfebmaraprmayjunjulaugsepoctnovdec";

    /** Relève les liens de l'appareil et le texte de leur ligne. */
    static String script(String codename) {
        if (!codename.matches("[a-z0-9_]+")) throw new IllegalArgumentException(codename);
        return "(function(){var o=[];document.querySelectorAll('a[href*=\"/dl/android/aosp/" + codename + "-\"]').forEach(function(a){"
                + "if(!/-factory-[0-9a-f]+\\.zip$/.test(a.href))return;var r=a.closest('tr');"
                + "o.push({u:a.href,v:r&&r.cells[0]?r.cells[0].textContent:'',t:r?r.textContent:''})});"
                + "return JSON.stringify(o)})()";
    }

    static List<Release> parse(String json) throws IOException {
        List<Release> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(json);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                String url = o.getString("u"), text = o.getString("v").replaceAll("\\s+", " ").trim();
                Matcher f = Pattern.compile("https://dl\\.google\\.com/dl/android/aosp/([a-z0-9_]+-([a-z0-9.]+)-factory-([0-9a-f]{8,})\\.zip)").matcher(url);
                if (!f.matches()) continue;
                Release r = new Release();
                r.version = f.group(2).toUpperCase(Locale.ROOT);
                Matcher os = Pattern.compile("^(\\d+)(\\.\\d+)*").matcher(text);
                r.os = os.find() ? "Android " + os.group(1) : "";
                Matcher d = Pattern.compile("\\b([A-Z][a-z]{2})[a-z]* (20\\d\\d)\\b").matcher(text);
                if (d.find()) {
                    int m = MONTHS.indexOf(d.group(1).toLowerCase(Locale.ROOT));
                    if (m >= 0 && m % 3 == 0) r.date = String.format(Locale.ROOT, "%s-%02d", d.group(2), m / 3 + 1);
                    // Ce qui suit la date précise l'opérateur ou la zone.
                    r.patch = text.substring(d.end()).replaceAll("^[ ,]+|[ )]+$", "");
                }
                r.computer = true;
                Job.Item it = new Job.Item();
                it.url = url;
                it.name = f.group(1);
                Matcher sum = Pattern.compile("(?<![0-9a-f])[0-9a-f]{64}(?![0-9a-f])").matcher(o.getString("t"));
                it.sum = "sha256:" + (sum.find() ? sum.group() : f.group(3));
                r.items.add(it);
                out.add(r);
            }
        } catch (JSONException e) {
            throw new IOException(T.t("Unreadable Google page"), e);
        }
        Collections.reverse(out); // Google liste de la plus ancienne à la plus récente.
        Collections.sort(out, (a, b) -> b.date.compareTo(a.date));
        return out;
    }
}
