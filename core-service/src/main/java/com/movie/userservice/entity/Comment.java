package com.movie.userservice.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.FetchType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;
import java.util.UUID;
import java.util.Set;
import java.util.HashSet;

@Entity
@Table(name = "comments")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Comment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "movie_id", nullable = false)
    private UUID movieId;

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    @Column(name = "content", nullable = false, length = 1000)
    private String content;

    /** Parent comment id when this is a reply; null for top-level comments. */
    @Column(name = "parent_id")
    private UUID parentId;

    /** Hidden by moderation; excluded from public listings. */
    @Column(name = "hidden", nullable = false, columnDefinition = "boolean default false")
    @Builder.Default
    private boolean hidden = false;

    @Column(name = "upvotes", nullable = false, columnDefinition = "int default 0")
    private int upvotes = 0;

    @Column(name = "downvotes", nullable = false, columnDefinition = "int default 0")
    private int downvotes = 0;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "comment_upvoters", joinColumns = @JoinColumn(name = "comment_id"))
    @Column(name = "account_id")
    @Builder.Default
    private Set<UUID> upvoters = new HashSet<>();

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "comment_downvoters", joinColumns = @JoinColumn(name = "comment_id"))
    @Column(name = "account_id")
    @Builder.Default
    private Set<UUID> downvoters = new HashSet<>();

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
