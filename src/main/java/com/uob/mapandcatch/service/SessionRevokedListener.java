package com.uob.mapandcatch.service;

import com.uob.mapandcatch.event.SessionRevoked;

import lombok.RequiredArgsConstructor;

import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.Map;

/** Tells a signed out session straight away, so its page goes back to the sign in screen without waiting. */
@Component
@RequiredArgsConstructor
public class SessionRevokedListener {
    private final NotificationHub hub;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void on(SessionRevoked event) {
        hub.closeSession(event.playerId(), event.sessionId(), "signed-out", Map.of());
    }
}
