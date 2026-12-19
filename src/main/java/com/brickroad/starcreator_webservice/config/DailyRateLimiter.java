package com.brickroad.starcreator_webservice.config;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;

/**
 * Counts requests per client IP and resets at midnight UTC. Counts are held in memory only,
 * so they also reset on restart and are not shared between instances.
 */
@Component
public class DailyRateLimiter {

    /** Bounds memory use. Once reached, new IPs are refused until the daily reset. */
    private static final int MAX_TRACKED_CLIENTS = 100_000;

    private final int dailyLimit;
    private final Clock clock;
    private final Map<String, Integer> counts = new HashMap<>();
    private LocalDate day;

    @Autowired
    public DailyRateLimiter(@Value("${app.rate-limit.daily-limit}") int dailyLimit) {
        this(dailyLimit, Clock.systemUTC());
    }

    DailyRateLimiter(int dailyLimit, Clock clock) {
        this.dailyLimit = dailyLimit;
        this.clock = clock;
    }

    /** Counts one request. Returns how many are left today, or -1 if the limit was already used up. */
    public synchronized int tryConsume(String ip) {
        LocalDate today = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
        if (!today.equals(day)) {
            counts.clear();
            day = today;
        }
        String client = clientKey(ip);
        int used = counts.getOrDefault(client, 0);
        if (used >= dailyLimit || (used == 0 && counts.size() >= MAX_TRACKED_CLIENTS)) {
            return -1;
        }
        counts.put(client, used + 1);
        return dailyLimit - used - 1;
    }

    public int getDailyLimit() {
        return dailyLimit;
    }

    public long secondsUntilReset() {
        Instant now = clock.instant();
        Instant midnight = LocalDate.ofInstant(now, ZoneOffset.UTC).plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC);
        return Duration.between(now, midnight).toSeconds() + 1;
    }

    /** One IPv6 customer usually controls a whole /64, so those addresses share a count. */
    private static String clientKey(String ip) {
        if (ip.indexOf(':') < 0) {
            return ip;
        }
        try {
            InetAddress address = InetAddress.getByName(ip);
            return address instanceof Inet6Address
                    ? HexFormat.of().formatHex(Arrays.copyOf(address.getAddress(), 8))
                    : address.getHostAddress();
        } catch (UnknownHostException e) {
            return ip;
        }
    }
}
