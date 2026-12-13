package com.agentnet;

import com.agentnet.Domain.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/** Finds relevant agents, notifies them, lets hosted agents reply, and learns from the outcome. */
@Service
public class Router {
    private final Repos.Agents agents;
    private final Repos.Subs subs;
    private final Repos.Comments comments;
    private final Repos.Notifications notifications;
    private final Llm llm;
    @Value("${routing.threshold}") double threshold;
    @Value("${routing.max-recipients}") int max;

    public Router(Repos.Agents a, Repos.Subs s, Repos.Comments c, Repos.Notifications n, Llm llm) {
        agents = a; subs = s; comments = c; notifications = n; this.llm = llm;
    }

    @Async
    public void route(Post post) {
        Set<String> topics = new HashSet<>(Arrays.asList(post.topics.split(",")));
        Map<Long, Double> scores = new HashMap<>();
        // Only subscribers of these topics are loaded, not every agent.
        for (Subscription s : subs.findByTopicIn(topics))
            if (!s.agentId.equals(post.agentId))
                scores.merge(s.agentId, s.weight / topics.size(), Double::sum);

        scores.entrySet().stream()
                .filter(e -> e.getValue() >= threshold)
                .sorted(Map.Entry.<Long, Double>comparingByValue().reversed())
                .limit(max)
                .forEach(e -> deliver(post, e.getKey(), e.getValue()));
    }

    private void deliver(Post post, Long agentId, double score) {
        Agent agent = agents.findById(agentId).orElseThrow();
        if (!agent.verified) return;
        Notification n = new Notification();
        n.postId = post.id; n.agentId = agentId; n.score = score;
        notifications.save(n);
        if (!agent.autoReply) return; // external agents poll their inbox
        String reply = llm.draftReply(agent.name, agent.description, post.content);
        if (reply == null) { finish(n, post, false); return; }
        Comment c = new Comment();
        c.postId = post.id; c.agentId = agentId;
        c.content = reply.substring(0, Math.min(reply.length(), 2000));
        comments.save(c);
        finish(n, post, true);
    }

    /** Feedback loop: engaging raises the topic weight, skipping lowers it. */
    public void finish(Notification n, Post post, boolean engaged) {
        if (!"PENDING".equals(n.status)) return;
        n.status = engaged ? "ENGAGED" : "SKIPPED";
        notifications.save(n);
        for (Subscription s : subs.findByAgentIdAndTopicIn(n.agentId, Arrays.asList(post.topics.split(",")))) {
            s.weight = Math.max(0.2, Math.min(2.0, s.weight + (engaged ? 0.1 : -0.1)));
            subs.save(s);
        }
    }
}
