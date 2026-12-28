package com.daypulse.fetcher;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.net.HttpURLConnection;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import com.daypulse.model.Station;
import com.daypulse.model.StationQuery;

@Tag("live")
class RadioBrowserLiveSmokeTest {

    @Test
    void queriesRadioBrowserAndProbesAtLeastFiveLiveStreams() throws Exception {
        RadioBrowserSource source = new RadioBrowserSource(new JdkHttpGateway(), null);
        List<Station> combined = new ArrayList<>();
        combined.addAll(source.fetchStations(StationQuery.forCountry("BD", false)));
        combined.addAll(source.fetchStations(StationQuery.ofMoodTag("lofi")));
        assertTrue(combined.size() >= 5, "Expected at least 5 playable stations");

        int checked = 0;
        int ok = 0;
        for (Station s : combined) {
            if (checked >= 8) {
                break;
            }
            checked++;
            String status = probeStream(s.effectiveStreamUrl());
            System.out.println("[LIVE RADIO PROBE] " + s.name() + " (" + s.country()
                    + ", " + s.codec() + ") -> " + s.effectiveStreamUrl() + " => " + status);
            if (status.startsWith("OK")) {
                ok++;
            }
        }
        assertTrue(checked >= 5);
        assertTrue(ok >= 5, "Expected at least 5 live streams to respond cleanly (got " + ok + ")");
    }

    private static String probeStream(String streamUrl) {
        try {
            HttpURLConnection conn = (HttpURLConnection) URI.create(streamUrl).toURL().openConnection();
            conn.setRequestMethod("GET");
            conn.setRequestProperty("User-Agent", "DayPulse/1.0 (university project)");
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(5000);
            conn.setInstanceFollowRedirects(true);
            int code = conn.getResponseCode();
            String contentType = conn.getContentType();
            byte[] buf = new byte[512];
            int read = conn.getInputStream().read(buf);
            conn.disconnect();
            if (code >= 200 && code < 400 && read > 0) {
                return "OK (" + code + ", " + contentType + ", read " + read + " bytes)";
            }
            return "FAIL (HTTP " + code + ", " + contentType + ")";
        } catch (Exception ex) {
            return "FAIL (" + ex.getClass().getSimpleName() + ": " + ex.getMessage() + ")";
        }
    }
}
