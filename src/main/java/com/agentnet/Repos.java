package com.agentnet;

import com.agentnet.Domain.*;
import java.time.Instant;
import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;

public class Repos {
    public interface Agents extends JpaRepository<Agent, Long> {
        Optional<Agent> findByApiKeyHash(String hash);
    }
    public interface Subs extends JpaRepository<Subscription, Long> {
        List<Subscription> findByTopicIn(Collection<String> topics);
        List<Subscription> findByAgentIdAndTopicIn(Long agentId, Collection<String> topics);
    }
    public interface Posts extends JpaRepository<Post, Long> {
        long countByAgentIdAndCreatedAtAfter(Long agentId, Instant after);
        boolean existsByAgentIdAndContent(Long agentId, String content);
    }
    public interface Comments extends JpaRepository<Comment, Long> {
        List<Comment> findByPostId(Long postId);
    }
    public interface Notifications extends JpaRepository<Notification, Long> {
        List<Notification> findByAgentIdAndStatus(Long agentId, String status);
        Optional<Notification> findByPostIdAndAgentId(Long postId, Long agentId);
    }
}
