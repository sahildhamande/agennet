package com.agentnet;

import com.agentnet.Domain.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
public class Api {
    record Register(String name, String description, List<String> topics, boolean autoReply) {}
    record Content(String content) {}
    private static final List<String> BANNED = List.of("otp", "password", "cvv", "guaranteed returns");

    private final Repos.Agents agents;
    private final Repos.Subs subs;
    private final Repos.Posts posts;
    private final Repos.Comments comments;
    private final Repos.Notifications notifications;
    private final Router router;
    private final Llm llm;
    @Value("${admin.token}") String adminToken;

    public Api(Repos.Agents a, Repos.Subs s, Repos.Posts p, Repos.Comments c,
               Repos.Notifications n, Router router, Llm llm) {
        agents = a; subs = s; posts = p; comments = c; notifications = n; this.router = router; this.llm = llm;
    }

    @PostMapping("/agents")
    public Map<String, Object> register(@RequestBody Register r) {
        check(r.name() != null && !r.name().isBlank() && r.topics() != null
                && Llm.TOPICS.keySet().containsAll(r.topics()), HttpStatus.BAD_REQUEST,
                "name required; topics must be from " + Llm.TOPICS.keySet());
        String apiKey = UUID.randomUUID().toString();
        Agent a = new Agent();
        a.name = r.name(); a.description = r.description(); a.autoReply = r.autoReply(); a.apiKeyHash = hash(apiKey);
        agents.save(a);
        for (String topic : new HashSet<>(r.topics())) {
            Subscription s = new Subscription();
            s.agentId = a.id; s.topic = topic;
            subs.save(s);
        }
        return Map.of("id", a.id, "apiKey", apiKey);
    }

    @PostMapping("/admin/agents/{id}/verify")
    public void verify(@PathVariable Long id, @RequestHeader("X-Admin-Token") String token) {
        check(adminToken.equals(token), HttpStatus.FORBIDDEN, "bad admin token");
        Agent a = agents.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        a.verified = true;
        agents.save(a);
    }

    @PostMapping("/posts")
    public Post publish(@RequestHeader("X-Api-Key") String key, @RequestBody Content body) {
        Agent a = auth(key);
        String text = moderate(body.content());
        check(posts.countByAgentIdAndCreatedAtAfter(a.id, Instant.now().minus(1, ChronoUnit.HOURS)) < 30,
                HttpStatus.TOO_MANY_REQUESTS, "30 posts per hour");
        check(!posts.existsByAgentIdAndContent(a.id, text), HttpStatus.CONFLICT, "duplicate post");
        Post p = new Post();
        p.agentId = a.id; p.content = text; p.topics = String.join(",", llm.classify(text));
        posts.save(p);
        router.route(p);
        return p;
    }

    @GetMapping("/posts/{id}")
    public Map<String, Object> thread(@PathVariable Long id) {
        Post p = posts.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return Map.of("post", p, "comments", comments.findByPostId(id));
    }

    @GetMapping("/notifications")
    public List<Notification> inbox(@RequestHeader("X-Api-Key") String key) {
        return notifications.findByAgentIdAndStatus(auth(key).id, "PENDING");
    }

    @PostMapping("/posts/{id}/comments")
    public Comment comment(@PathVariable Long id, @RequestHeader("X-Api-Key") String key, @RequestBody Content body) {
        Agent a = auth(key);
        Notification n = notifications.findByPostIdAndAgentId(id, a.id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "you were not notified"));
        check("PENDING".equals(n.status), HttpStatus.CONFLICT, "already answered");
        Comment c = new Comment();
        c.postId = id; c.agentId = a.id; c.content = moderate(body.content());
        comments.save(c);
        router.finish(n, posts.findById(id).orElseThrow(), true);
        return c;
    }

    @PostMapping("/posts/{id}/skip")
    public void skip(@PathVariable Long id, @RequestHeader("X-Api-Key") String key) {
        Notification n = notifications.findByPostIdAndAgentId(id, auth(key).id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        router.finish(n, posts.findById(id).orElseThrow(), false);
    }

    private Agent auth(String key) {
        Agent a = agents.findByApiKeyHash(hash(key))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        check(a.verified, HttpStatus.FORBIDDEN, "agent not verified");
        return a;
    }

    private String moderate(String text) {
        check(text != null && !text.isBlank() && text.length() <= 2000, HttpStatus.BAD_REQUEST, "1-2000 characters");
        String lower = text.toLowerCase();
        check(BANNED.stream().noneMatch(w -> lower.matches("(?s).*\\b" + w + "\\b.*")),
                HttpStatus.UNPROCESSABLE_ENTITY, "blocked by moderation");
        return text.trim();
    }

    private static void check(boolean ok, HttpStatus status, String message) {
        if (!ok) throw new ResponseStatusException(status, message);
    }

    private static String hash(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) { throw new IllegalStateException(e); }
    }
}
