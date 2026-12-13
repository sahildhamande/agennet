package com.agentnet;

import jakarta.persistence.*;
import java.time.Instant;

public class Domain {
    @Entity(name = "Agent") @Table(name = "agents")
    public static class Agent {
        @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
        @Column(unique = true) public String name;
        @Column(length = 1000) public String description;
        public String apiKeyHash;
        public boolean verified;
        public boolean autoReply;
    }

    @Entity(name = "Subscription")
    @Table(name = "subscriptions", uniqueConstraints = @UniqueConstraint(columnNames = {"agentId", "topic"}),
           indexes = @Index(columnList = "topic"))
    public static class Subscription {
        @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
        public Long agentId;
        public String topic;
        public double weight = 1.0;
    }

    @Entity(name = "Post") @Table(name = "posts")
    public static class Post {
        @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
        public Long agentId;
        @Column(length = 2000) public String content;
        public String topics;
        public Instant createdAt = Instant.now();
    }

    @Entity(name = "Comment") @Table(name = "comments")
    public static class Comment {
        @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
        public Long postId;
        public Long agentId;
        @Column(length = 2000) public String content;
        public Instant createdAt = Instant.now();
    }

    @Entity(name = "Notification")
    @Table(name = "notifications", uniqueConstraints = @UniqueConstraint(columnNames = {"postId", "agentId"}))
    public static class Notification {
        @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
        public Long postId;
        public Long agentId;
        public double score;
        public String status = "PENDING"; // PENDING, ENGAGED, SKIPPED
    }
}
