package com.example.learninghub.platform.user;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Answers "who is the learner of this request?".
 * <p>
 * There is no login yet, so it always returns the default learner seeded by the first
 * migration. When authentication is added, only this class changes (e.g. read the id from
 * the Spring Security principal); every query is already scoped by user id.
 */
@Component
public class CurrentUser {

    private final UUID defaultUserId;

    public CurrentUser(@Value("${learninghub.default-user-id}") UUID defaultUserId) {
        this.defaultUserId = defaultUserId;
    }

    public UUID id() {
        return defaultUserId;
    }
}
