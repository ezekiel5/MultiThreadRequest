package de.hainam.app.learn.springboot;

import lombok.extern.slf4j.Slf4j;

import java.net.http.HttpHeaders;
import java.time.Instant;

@Slf4j
public class Throttle {
    private int remaining = 50;
    private long resetEpoch = 0;

    public synchronized void acquire() {
        try {
            if (remaining <= 0) {
                long now = System.currentTimeMillis() / 1000;
                long wait = resetEpoch - now;

                Thread.sleep(Math.max(wait, 1) * 1000);
                return;
            }

            if (remaining <= 5) {
                Thread.sleep(800);
            } else if (remaining <= 15) {
                Thread.sleep(300);
            } else if (remaining <= 20) {
                Thread.sleep(200);
            } else {
                Thread.sleep(50);
            }
        } catch (final Exception ignored) {

        }
    }

    public synchronized void update(final HttpHeaders headers) {

        headers.firstValue("X-RateLimit-Remaining")
                .ifPresent(v -> remaining = Integer.parseInt(v));

        headers.firstValue("X-RateLimit-Reset")
                .ifPresent(v -> {
                    try {
                        String normalized = v;

                        // Handle on format for example 2026-06-13T10:31Z
                        if (v.matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}Z")) {
                            normalized = v.replace("Z", ":00Z");
                        }

                        resetEpoch = Instant.parse(normalized).toEpochMilli();
                    } catch (final Exception ignored) {
                        log.warn("Fail to normalized X-RateLimit-Reset " + v + " as handle throttle");
                    }
                });
    }

    public synchronized void handleOnTooManyRequestCode429(final HttpHeaders headers) {

        headers.firstValue("Retry-After")
                .ifPresent(v -> {
                    try {
                        Thread.sleep(Long.parseLong(v) * 1000);
                    } catch (Exception ignored) {}
                });

        remaining = 0;
    }
}