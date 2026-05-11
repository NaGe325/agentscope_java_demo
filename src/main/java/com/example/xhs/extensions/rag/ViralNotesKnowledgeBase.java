package com.example.xhs.extensions.rag;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agentscope.core.embedding.dashscope.DashScopeTextEmbedding;
import io.agentscope.core.message.TextBlock;
import io.agentscope.core.rag.Knowledge;
import io.agentscope.core.rag.knowledge.SimpleKnowledge;
import io.agentscope.core.rag.model.Document;
import io.agentscope.core.rag.model.DocumentMetadata;
import io.agentscope.core.rag.store.InMemoryStore;
import java.io.InputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * In-memory RAG knowledge base over a generic xiaohongshu viral-notes corpus
 * ({@code resources/viral_notes.json}).
 *
 * <p>Used by the Retriever agent to find externally-verified hit-pattern references
 * when grading or rewriting a post, regardless of the current creator's niche.
 */
public final class ViralNotesKnowledgeBase {

    public static final int EMBEDDING_DIM = 1024;
    private static final String RESOURCE = "/viral_notes.json";

    private ViralNotesKnowledgeBase() {}

    public static Knowledge build(String dashScopeApiKey) {
        DashScopeTextEmbedding embedding = DashScopeTextEmbedding.builder()
                .apiKey(dashScopeApiKey)
                .modelName("text-embedding-v3")
                .dimensions(EMBEDDING_DIM)
                .build();

        InMemoryStore store = InMemoryStore.builder()
                .dimensions(EMBEDDING_DIM)
                .build();

        SimpleKnowledge knowledge = SimpleKnowledge.builder()
                .embeddingModel(embedding)
                .embeddingStore(store)
                .build();

        List<Document> docs = loadDocuments();
        knowledge.addDocuments(docs).block(Duration.ofMinutes(2));
        System.out.println("📚 RAG[爆款库] 就绪: 已索引 " + docs.size() + " 篇外部爆款笔记");
        return knowledge;
    }

    private static List<Document> loadDocuments() {
        try (InputStream in = ViralNotesKnowledgeBase.class.getResourceAsStream(RESOURCE)) {
            if (in == null) throw new IllegalStateException(RESOURCE + " 不在 classpath 上");
            JsonNode root = new ObjectMapper().readTree(in);
            List<Document> docs = new ArrayList<>();
            for (JsonNode n : root) {
                String id = n.path("id").asText();
                String category = n.path("category").asText();
                String title = n.path("title").asText();
                String excerpt = n.path("excerpt").asText();
                int likes = n.path("likes").asInt();

                StringBuilder tagBuf = new StringBuilder();
                for (JsonNode t : n.withArray("tags")) {
                    if (tagBuf.length() > 0) tagBuf.append(' ');
                    tagBuf.append('#').append(t.asText());
                }
                StringBuilder patBuf = new StringBuilder();
                for (JsonNode p : n.withArray("patterns")) {
                    if (patBuf.length() > 0) patBuf.append('、');
                    patBuf.append(p.asText());
                }

                String text = "[%s|%s] %s | %s | 套路: %s | %d赞"
                        .formatted(id, category, title, excerpt, patBuf, likes);

                DocumentMetadata meta = DocumentMetadata.builder()
                        .content(TextBlock.builder().text(text).build())
                        .docId(id)
                        .chunkId(id + "#0")
                        .addPayload("category", category)
                        .addPayload("title", title)
                        .addPayload("likes", likes)
                        .addPayload("tags", tagBuf.toString())
                        .addPayload("patterns", patBuf.toString())
                        .addPayload("source", "viral_notes")
                        .build();
                docs.add(new Document(meta));
            }
            return docs;
        } catch (Exception e) {
            throw new RuntimeException("加载 viral_notes.json 失败: " + e.getMessage(), e);
        }
    }
}
