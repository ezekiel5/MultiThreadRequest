package de.hainam.app.learn.springboot;

import com.fasterxml.jackson.core.type.TypeReference;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;

public class Main {

    private static final int THREAD_COUNT = 1000;
    private static final int CHUNK_SIZE = 50;

    public static void main(String[] args) throws Exception {

        String issueKey = "MP-1";

        Throttle throttle = new Throttle();

        HttpClient client = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_2)
                .connectTimeout(Duration.ofSeconds(20))
                .build();

        IssueClient propertyClient =
                new IssueClient(client, throttle);

        // long start = System.currentTimeMillis();

        int index = 0;
        while(true) {
            System.out.println("performed: " + index);
            mainMethod(propertyClient, issueKey);
            index++;
        }

//       final List<Attachment> attachments = new ArrayList<>();
//       for (int i = 0; i < 10000; i++) {
//           final Attachment attachment = new Attachment();
//           attachment.id = String.valueOf(i);
//           attachment.name = "name item " + i;
//           attachment.url = "teeeeeeeeeeeeeeeeeeeeeeeeeskfjsfjesjfiesjfijsfljsifjsifjsijfijseijfsijj" + i;
//           attachments.add(attachment);
//       }
//
//       writeAttachments(propertyClient, issueKey, attachments);
    }

    // =====================================================
    // MAIN FLOW
    // =====================================================
    private static void mainMethod(
            IssueClient propertyClient,
            String issueKey
    ) throws Exception {

        List<Attachment> attachments =
                readAttachments(propertyClient, issueKey);

        if (attachments.size() != 10000) {
            throw new Exception("Size not match " + attachments.size());
        }

        writeAttachments(propertyClient, issueKey, attachments);

        List<Attachment> attachments2 =
                readAttachments(propertyClient, issueKey);

        if (attachments.size() != attachments2.size()) {
            throw new Exception("Size don't match");
        }

        compare(attachments, attachments2);
    }

    private static void compare(
            List<Attachment> a,
            List<Attachment> b
    ) {

        if (a.size() != b.size()) {
            throw new RuntimeException(
                    "SIZE MISMATCH: " + a.size() + " vs " + b.size()
            );
        }

        Map<String, Attachment> mapA = new HashMap<>();
        for (Attachment x : a) {
            mapA.put(x.id, x);
        }

        for (Attachment y : b) {

            Attachment x = mapA.get(y.id);

            if (x == null) {
                throw new RuntimeException("MISSING ID: " + y.id);
            }

            if (!equalsAttachment(x, y)) {
                throw new RuntimeException("DIFF FOUND ID: " + y.id);
            }
        }
    }

    private static boolean equalsAttachment(
            Attachment a,
            Attachment b
    ) {
        return safe(a.id).equals(safe(b.id))
                && safe(a.name).equals(safe(b.name))
                && safe(a.url).equals(safe(b.url));
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }

    // =====================================================
    // READ (PARALLEL SAFE, NO SLEEP PER TASK)
    // =====================================================
    private static List<Attachment> readAttachments(
            IssueClient propertyClient,
            String issueKey
    ) throws Exception {

        SyncMeta meta = propertyClient.getProperty(
                issueKey,
                "attachment.sync.meta",
                new TypeReference<SyncMeta>() {}
        );

        if (meta == null) {
            throw new Exception("Fail to get meta data");
        }

        int chunkCount = meta.chunks;

        ExecutorService pool =
                Executors.newFixedThreadPool(THREAD_COUNT);

        try {

            List<Future<List<Attachment>>> futures =
                    new ArrayList<>();

            for (int i = 0; i < chunkCount; i++) {

                final int idx = i;

                futures.add(pool.submit(() ->
                        propertyClient.getProperty(
                                issueKey,
                                "attachment.sync." + idx,
                                listType()
                        )
                ));
            }

            List<Attachment> result = new ArrayList<>();

            for (Future<List<Attachment>> future : futures) {
                result.addAll(future.get());
            }

            return result;

        } finally {
            pool.shutdown();
        }
    }

    // =====================================================
    // WRITE (OPTION A: BATCH + PARALLEL + PAUSE)
    // =====================================================
    private static void writeAttachments(
            IssueClient propertyClient,
            String issueKey,
            List<Attachment> attachments
    ) throws Exception {

        List<List<Attachment>> chunks =
                ChunkUtil.chunk(attachments, CHUNK_SIZE);

        ExecutorService pool =
                Executors.newFixedThreadPool(THREAD_COUNT);

        try {

            List<Future<?>> futures = new ArrayList<>();

            for (int i = 0; i < chunks.size(); i++) {

                final int idx = i;
                final List<Attachment> chunk = chunks.get(i);

                futures.add(pool.submit(() -> {

                    propertyClient.putProperty(
                            issueKey,
                            "attachment.sync." + idx,
                            chunk
                    );

                    return null;
                }));
            }

            // flush remaining tasks
            for (Future<?> f : futures) {
                f.get();
            }

            // write metadata LAST (important consistency)
            SyncMeta meta = new SyncMeta();
            meta.chunks = chunks.size();

            propertyClient.putProperty(
                    issueKey,
                    "attachment.sync.meta",
                    meta
            );

        } finally {
            pool.shutdown();
        }
    }

    // =====================================================
    // TYPE HELPERS
    // =====================================================
    private static TypeReference<List<Attachment>> listType() {
        return new TypeReference<>() {};
    }
}