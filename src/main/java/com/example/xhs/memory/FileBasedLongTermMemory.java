package com.example.xhs.memory;

import com.example.xhs.model.UserPreference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import io.agentscope.core.memory.LongTermMemory;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.TextBlock;
import io.agentscope.core.message.ContentBlock;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import reactor.core.publisher.Mono;

/**
 * Local-disk implementation of {@link LongTermMemory}, persisting per-user preferences
 * as a JSON file.
 *
 * <p>Why this exists: {@code LongTermMemory} is an interface; the bundled implementations
 * (Bailian / Mem0 / ReMe) all require external services. For a self-contained demo
 * we need something that survives across JVM restarts but needs no infrastructure.
 *
 * <p>Contract:
 * <ul>
 *   <li>{@code record(messages)} appends a one-line synopsis (the last user/assistant
 *       message text) to the user's history. The Memorizer agent is what decides what
 *       to write — we just persist whatever it sends us.</li>
 *   <li>{@code retrieve(query)} returns the cumulative {@link UserPreference#summarize()},
 *       which the agent injects into its system prompt.</li>
 * </ul>
 */
public class FileBasedLongTermMemory implements LongTermMemory {

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .enable(SerializationFeature.INDENT_OUTPUT);
    private static final int MAX_HISTORY = 10;

    private final Path storeFile;
    private final String userId;

    public FileBasedLongTermMemory(Path storeFile, String userId) {
        this.storeFile = storeFile;
        this.userId = userId;
    }

    @Override
    public Mono<Void> record(java.util.List<Msg> messages) {
        return Mono.fromRunnable(() -> {
            try {
                UserPreference pref = loadOrInit();
                pref.submissionCount++;
                String synopsis = extractText(messages);
                if (!synopsis.isBlank()) {
                    pref.historyHighlights.add(synopsis);
                    while (pref.historyHighlights.size() > MAX_HISTORY) {
                        pref.historyHighlights.remove(0);
                    }
                }
                save(pref);
            } catch (IOException e) {
                System.err.println("⚠️ LongTermMemory record 失败: " + e.getMessage());
            }
        });
    }

    @Override
    public Mono<String> retrieve(Msg query) {
        return Mono.fromCallable(() -> {
            UserPreference pref = loadOrInit();
            return pref.summarize();
        });
    }

    /** Hook used by Memorizer agent to merge in agent-derived insights (categories, traits, pitfalls). */
    public synchronized void mergePreference(UserPreference incoming) throws IOException {
        UserPreference existing = loadOrInit();
        if (incoming.preferredCategories != null) {
            for (String c : incoming.preferredCategories) {
                if (!existing.preferredCategories.contains(c)) existing.preferredCategories.add(c);
            }
        }
        if (incoming.commonStyleTraits != null) {
            for (String s : incoming.commonStyleTraits) {
                if (!existing.commonStyleTraits.contains(s)) existing.commonStyleTraits.add(s);
            }
        }
        if (incoming.recurringPitfalls != null) {
            for (String p : incoming.recurringPitfalls) {
                if (!existing.recurringPitfalls.contains(p)) existing.recurringPitfalls.add(p);
            }
        }
        save(existing);
    }

    public UserPreference loadOrInit() throws IOException {
        if (!Files.exists(storeFile)) {
            return new UserPreference(userId);
        }
        return MAPPER.readValue(storeFile.toFile(), UserPreference.class);
    }

    private void save(UserPreference pref) throws IOException {
        Files.createDirectories(storeFile.getParent());
        MAPPER.writeValue(storeFile.toFile(), pref);
    }

    private static String extractText(java.util.List<Msg> messages) {
        if (messages == null || messages.isEmpty()) return "";
        Msg last = messages.get(messages.size() - 1);
        StringBuilder sb = new StringBuilder();
        for (ContentBlock b : last.getContent()) {
            if (b instanceof TextBlock t) {
                if (sb.length() > 0) sb.append(' ');
                sb.append(t.getText());
            }
        }
        String s = sb.toString().trim();
        return s.length() > 200 ? s.substring(0, 200) + "..." : s;
    }
}
