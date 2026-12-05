package com.daypulse.sound;

import com.daypulse.net.JdkHttpGateway;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.net.HttpURLConnection;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@Tag("live")
class RadioBrowserLiveSmokeTest {

    @Test
    void queriesRadioBrowserAndProbesAtLeastFiveLiveStreams() throws Exception {
        RadioBrowserSource source = new RadioBrowserSource(new JdkHttpGateway(), null);
        List<Track> combined = new ArrayList<>();
        combined.addAll(source.browse("", "", "BD"));
        combined.addAll(source.browse("", "lofi", ""));
        assertTrue(combined.size() >= 5, "Expected at least 5 stations");

        int checked = 0;
        int ok = 0;
        for (Track t : combined) {
            if (!(t instanceof RadioStationTrack rs) || checked >= 8) {
                continue;
            }
            checked++;
            String status = probeStream(rs.getStreamUrl());
            System.out.println("[LIVE RADIO PROBE] " + rs.getTitle() + " (" + rs.getCountryCode()
                    + ", " + rs.getCodec() + ") -> " + rs.getStreamUrl() + " => " + status);
            if (status.startsWith("OK")) {
                ok++;
            }
        }
        assertTrue(checked >= 5);
        assertTrue(ok >= 1, "At least one live radio stream should respond");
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
