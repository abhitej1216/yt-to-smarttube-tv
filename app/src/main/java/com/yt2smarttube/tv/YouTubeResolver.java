package com.yt2smarttube.tv;

import android.util.Log;
import android.util.LruCache;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

public final class YouTubeResolver {

    private static final String TAG = "YT2SmartTube";
    private static final Pattern VIDEO_ID_ONLY = Pattern.compile("^[A-Za-z0-9_-]{11}$");
    private static final Pattern WATCH_URL_ID = Pattern.compile("(?:v=|youtu\\.be/|/shorts/|/embed/)([A-Za-z0-9_-]{11})");
    private static final Pattern HTML_VIDEO_ID = Pattern.compile("\"videoId\"\\s*:\\s*\"([A-Za-z0-9_-]{11})\"");

    private static final Set<String> SKIP_JSON_KEYS = new HashSet<>(Arrays.asList(
            "responseContext", "topbar", "trackingParams", "clickTrackingParams",
            "thumbnail", "accessibility", "badges", "detailedMetadataSnippets"
    ));

    private static final LruCache<String, String> CACHE = new LruCache<>(100);

    private YouTubeResolver() {}

    public static String extractDirectVideoId(String mediaId, String mediaUri) {
        String fromUri = extractFromString(mediaUri);
        if (fromUri != null) {
            return fromUri;
        }
        return extractFromString(mediaId);
    }

    private static String extractFromString(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (VIDEO_ID_ONLY.matcher(trimmed).matches()) {
            return trimmed;
        }
        Matcher m = WATCH_URL_ID.matcher(trimmed);
        if (m.find()) {
            return m.group(1);
        }
        return null;
    }

    public static String resolveVideoId(String title, String channel, long durationMs) {
        if (title == null || title.trim().isEmpty()) {
            return null;
        }
        String cleanTitle = title.trim();
        String cleanChannel = channel == null ? "" : channel.trim();
        String cacheKey = (cleanTitle + "|" + cleanChannel).toLowerCase(Locale.US);

        String cached = CACHE.get(cacheKey);
        if (cached != null) {
            return cached;
        }

        long start = System.currentTimeMillis();
        String query = cleanChannel.isEmpty() ? cleanTitle : (cleanTitle + " " + cleanChannel);

        String resolved = searchInnerTube(query, cleanTitle, cleanChannel, durationMs);
        String source = "innertube";
        if (resolved == null) {
            source = "html_fallback";
            resolved = searchHtmlFallback(query);
        }

        Log.d(TAG, "Resolved [" + cleanTitle + "] -> " + resolved + " via " + source
                + " in " + (System.currentTimeMillis() - start) + "ms");

        if (resolved != null) {
            CACHE.put(cacheKey, resolved);
        }
        return resolved;
    }

    private static String searchInnerTube(String query, String targetTitle, String targetChannel, long targetDurationMs) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL("https://www.youtube.com/youtubei/v1/search?prettyPrint=false");
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(4000);
            conn.setReadTimeout(4000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            conn.setRequestProperty("Accept-Encoding", "gzip");
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36");

            JSONObject client = new JSONObject();
            client.put("clientName", "WEB");
            client.put("clientVersion", "2.20250101.00.00");
            client.put("hl", "en");
            client.put("gl", "US");

            JSONObject context = new JSONObject();
            context.put("client", client);

            JSONObject body = new JSONObject();
            body.put("context", context);
            body.put("query", query);

            byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(payload);
            }

            if (conn.getResponseCode() < 200 || conn.getResponseCode() >= 300) {
                return null;
            }

            String jsonText = readStream(conn.getInputStream(), conn.getContentEncoding());
            JSONObject root = new JSONObject(jsonText);
            List<Candidate> candidates = new ArrayList<>();
            collectCandidates(root, candidates);

            return pickBestCandidate(candidates, targetTitle, targetChannel, targetDurationMs);
        } catch (Exception e) {
            Log.w(TAG, "InnerTube search failed: " + e.getMessage());
            return null;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static String searchHtmlFallback(String query) {
        HttpURLConnection conn = null;
        try {
            String encoded = URLEncoder.encode(query, "UTF-8");
            URL url = new URL("https://www.youtube.com/results?search_query=" + encoded);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(4000);
            conn.setReadTimeout(4000);
            conn.setRequestProperty("Accept-Encoding", "gzip");
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36");

            if (conn.getResponseCode() < 200 || conn.getResponseCode() >= 300) {
                return null;
            }

            String html = readStream(conn.getInputStream(), conn.getContentEncoding());
            Matcher m = HTML_VIDEO_ID.matcher(html);
            if (m.find()) {
                return m.group(1);
            }
        } catch (Exception ignored) {
            // Fall through
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
        return null;
    }

    private static void collectCandidates(Object node, List<Candidate> out) {
        if (out.size() >= 25 || node == null) {
            return;
        }
        if (node instanceof JSONObject) {
            JSONObject obj = (JSONObject) node;
            if (obj.has("videoRenderer")) {
                parseRenderer(obj.optJSONObject("videoRenderer"), out);
            } else if (obj.has("videoWithContextRenderer")) {
                parseRenderer(obj.optJSONObject("videoWithContextRenderer"), out);
            } else if (obj.has("compactVideoRenderer")) {
                parseRenderer(obj.optJSONObject("compactVideoRenderer"), out);
            }

            Iterator<String> keys = obj.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                if (!SKIP_JSON_KEYS.contains(k)
                        && !"videoRenderer".equals(k)
                        && !"videoWithContextRenderer".equals(k)
                        && !"compactVideoRenderer".equals(k)) {
                    collectCandidates(obj.opt(k), out);
                }
            }
        } else if (node instanceof JSONArray) {
            JSONArray arr = (JSONArray) node;
            for (int i = 0; i < arr.length(); i++) {
                collectCandidates(arr.opt(i), out);
            }
        }
    }

    private static void parseRenderer(JSONObject renderer, List<Candidate> out) {
        if (renderer == null) {
            return;
        }
        String videoId = renderer.optString("videoId", "");
        if (!VIDEO_ID_ONLY.matcher(videoId).matches()) {
            return;
        }

        String title = extractText(renderer.optJSONObject("title"));
        if (title.isEmpty()) {
            title = extractText(renderer.optJSONObject("headline"));
        }

        String channel = extractText(renderer.optJSONObject("ownerText"));
        if (channel.isEmpty()) {
            channel = extractText(renderer.optJSONObject("shortBylineText"));
        }
        if (channel.isEmpty()) {
            channel = extractText(renderer.optJSONObject("byline"));
        }

        String lengthText = extractText(renderer.optJSONObject("lengthText"));
        long durationSec = parseDurationSeconds(lengthText);

        out.add(new Candidate(videoId, title, channel, durationSec));
    }

    private static String extractText(JSONObject textObj) {
        if (textObj == null) {
            return "";
        }
        if (textObj.has("simpleText")) {
            return textObj.optString("simpleText", "");
        }
        JSONArray runs = textObj.optJSONArray("runs");
        if (runs != null && runs.length() > 0) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < runs.length(); i++) {
                JSONObject run = runs.optJSONObject(i);
                if (run != null) {
                    sb.append(run.optString("text", ""));
                }
            }
            return sb.toString();
        }
        return "";
    }

    private static String pickBestCandidate(List<Candidate> candidates, String targetTitle, String targetChannel, long targetDurationMs) {
        if (candidates.isEmpty()) {
            return null;
        }

        String normTitle = normalize(targetTitle);
        String normChannel = normalize(targetChannel);
        long targetSec = targetDurationMs > 0 ? targetDurationMs / 1000L : -1;

        Candidate best = candidates.get(0);
        int bestScore = Integer.MIN_VALUE;

        for (int i = 0; i < candidates.size(); i++) {
            Candidate c = candidates.get(i);
            int score = Math.max(0, 20 - i * 2); // Slight rank preference for top YouTube search hits

            String candTitle = normalize(c.title);
            String candChannel = normalize(c.channel);

            if (!normTitle.isEmpty() && !candTitle.isEmpty()) {
                if (candTitle.equals(normTitle)) {
                    score += 120;
                } else if (candTitle.contains(normTitle) || normTitle.contains(candTitle)) {
                    score += 70;
                } else {
                    score += (int) (tokenOverlap(normTitle, candTitle) * 80);
                }
            }

            if (!normChannel.isEmpty() && !candChannel.isEmpty()) {
                if (candChannel.equals(normChannel)) {
                    score += 60;
                } else if (candChannel.contains(normChannel) || normChannel.contains(candChannel)) {
                    score += 35;
                }
            }

            if (targetSec > 0 && c.durationSec > 0) {
                long diff = Math.abs(targetSec - c.durationSec);
                if (diff <= 3) {
                    score += 35;
                } else if (diff <= 10) {
                    score += 15;
                }
            }

            if (score > bestScore) {
                bestScore = score;
                best = c;
            }
        }

        return best.videoId;
    }

    private static String normalize(String s) {
        if (s == null) {
            return "";
        }
        return s.toLowerCase(Locale.US)
                .replaceAll("[^a-z0-9\\s]", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private static double tokenOverlap(String a, String b) {
        Set<String> setA = new HashSet<>(Arrays.asList(a.split(" ")));
        Set<String> setB = new HashSet<>(Arrays.asList(b.split(" ")));
        setA.remove("");
        setB.remove("");
        if (setA.isEmpty() || setB.isEmpty()) {
            return 0.0;
        }
        int matches = 0;
        for (String token : setA) {
            if (setB.contains(token)) {
                matches++;
            }
        }
        return (double) matches / Math.max(setA.size(), setB.size());
    }

    private static long parseDurationSeconds(String text) {
        if (text == null || text.trim().isEmpty()) {
            return -1;
        }
        String[] parts = text.trim().split(":");
        try {
            long total = 0;
            for (String p : parts) {
                total = total * 60 + Long.parseLong(p.trim());
            }
            return total;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static String readStream(InputStream is, String contentEncoding) throws Exception {
        InputStream stream = is;
        if (contentEncoding != null && contentEncoding.toLowerCase(Locale.US).contains("gzip")) {
            stream = new GZIPInputStream(is);
        }
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line);
            }
        }
        return sb.toString();
    }

    private static final class Candidate {
        final String videoId;
        final String title;
        final String channel;
        final long durationSec;

        Candidate(String videoId, String title, String channel, long durationSec) {
            this.videoId = videoId;
            this.title = title;
            this.channel = channel;
            this.durationSec = durationSec;
        }
    }
}
