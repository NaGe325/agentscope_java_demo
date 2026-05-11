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
 * Second, creator-scoped RAG store — indexes the <em>creator's own</em> past posts
 * from {@code resources/creator/creator_past_posts.json}.
 *
 * <p>Why a separate store? Mixing the creator's own posts into the generic viral
 * corpus would let the Retriever return posts the creator already wrote (low value
 * for "fresh inspiration"). Keeping them separated lets the Scorer reason about
 * style continuity while the Generator/Retriever still surface fresh hits from
 * the broader corpus.
 */
public final class CreatorPostsKnowledgeBase {

    public static final int EMBEDDING_DIM = 1024;
    private static final String RESOURCE = "/creator/creator_past_posts.json";

    private CreatorPostsKnowledgeBase() {}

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
        System.out.println("📒 RAG[博主历史] 就绪: 已索引 " + docs.size() + " 篇博主历史笔记");
        return knowledge;
    }

    private static List<Document> loadDocuments() {
        try (InputStream in = CreatorPostsKnowledgeBase.class.getResourceAsStream(RESOURCE)) {
            if (in == null) throw new IllegalStateException(RESOURCE + " 不在 classpath 上");
            JsonNode root = new ObjectMapper().readTree(in);
            List<Document> docs = new ArrayList<>();
            for (JsonNode n : root) {
                String id = n.path("id").asText();
                String category = n.path("category").asText();
                String title = n.path("title").asText();
                String excerpt = n.path("excerpt").asText();
                String publishDate = n.path("publish_date").asText();
                int likes = n.path("likes").asInt();
                int comments = n.path("comments").asInt();
                int views = n.path("views").asInt();

                StringBuilder patBuf = new StringBuilder();
                for (JsonNode p : n.withArray("patterns")) {
                    if (patBuf.length() > 0) patBuf.append('、');
                    patBuf.append(p.asText());
                }

                String text = "[%s|%s|%s] %s | %s | 套路: %s | %d赞 %d评 %d看"
                        .formatted(id, category, publishDate, title, excerpt, patBuf, likes, comments, views);

                DocumentMetadata meta = DocumentMetadata.builder()
                        .content(TextBlock.builder().text(text).build())
                        .docId(id)
                        .chunkId(id + "#0")
                        .addPayload("category", category)
                        .addPayload("title", title)
                        .addPayload("publish_date", publishDate)
                        .addPayload("likes", likes)
                        .addPayload("comments", comments)
                        .addPayload("views", views)
                        .addPayload("patterns", patBuf.toString())
                        .addPayload("source", "creator_history")
                        .build();
                docs.add(new Document(meta));
            }
            return docs;
        } catch (Exception e) {
            throw new RuntimeException("加载 creator_past_posts.json 失败: " + e.getMessage(), e);
        }
    }
}
