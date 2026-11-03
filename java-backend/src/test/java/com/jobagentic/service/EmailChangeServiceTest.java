package com.jobagentic.service;

import com.jobagentic.model.User;
import com.jobagentic.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EmailChangeServiceTest {

    @Mock
    private UserRepository users;
    @Mock
    private OneTimeCodeService codes;
    @Mock
    private EmailPolicy emailPolicy;
    @Mock
    private ResumeCorpusStore corpus;
    @Mock
    private AuditLog audit;

    private EmailChangeService service;
    private User user;

    @BeforeEach
    void setUp() {
        service = new EmailChangeService(users, codes, emailPolicy, corpus, audit);
        user = User.builder()
            .id(1L)
            .email("old@example.com")
            .emailCanonical("old@example.com")
            .tokenVersion(0)
            .build();
    }

    @Test
    void requestStoresTheProposedAddressAndSendsTheCodeThere() {
        when(users.findByEmailCanonical("new@example.com")).thenReturn(Optional.empty());
        when(emailPolicy.rejectionReasonForChange("new@example.com")).thenReturn(Optional.empty());
        when(users.findById(1L)).thenReturn(Optional.of(user));
        when(codes.newCode()).thenReturn("123456");
        when(codes.hash("123456")).thenReturn("hashed-code");
        when(codes.expiryFromNow()).thenReturn(LocalDateTime.now().plusMinutes(10));

        String pending = service.request(user, " New@Example.com ");

        assertThat(pending).isEqualTo("new@example.com");
        assertThat(user.getPendingEmail()).isEqualTo("new@example.com");
        assertThat(user.getEmailChangeCode()).isEqualTo("hashed-code");
        assertThat(user.getEmailChangeExpiry()).isAfter(LocalDateTime.now());
        assertThat(user.getEmail()).isEqualTo("old@example.com");
        verify(users).save(user);
        verify(codes).deliverCodeTo(eq("new@example.com"), eq("123456"), anyString(), contains("123456"));
        verify(codes).deliverNotice(eq(user), anyString(), contains("new@example.com"));
        verify(audit).emailChangeRequested(1L);
    }

    @Test
    void confirmMovesTheAccountAndRetiresOldSessions() {
        user.setPendingEmail("new@example.com");
        user.setEmailChangeCode("hashed-code");
        user.setEmailChangeExpiry(LocalDateTime.now().plusMinutes(5));
        when(users.findById(1L)).thenReturn(Optional.of(user));
        when(codes.matches("123456", "hashed-code")).thenReturn(true);
        when(users.findByEmailCanonical("new@example.com")).thenReturn(Optional.empty());
        when(corpus.renameSubjectHash(anyString(), anyString())).thenReturn(1);

        User updated = service.confirm(user, "123456");

        assertThat(updated.getEmail()).isEqualTo("new@example.com");
        assertThat(updated.getEmailCanonical()).isEqualTo("new@example.com");
        assertThat(updated.isEmailVerified()).isTrue();
        assertThat(updated.getPendingEmail()).isNull();
        assertThat(updated.getEmailChangeCode()).isNull();
        assertThat(updated.getTokenVersion()).isEqualTo(1);
        verify(corpus).renameSubjectHash(
            ResumeCorpusStore.subjectHash("old@example.com"),
            ResumeCorpusStore.subjectHash("new@example.com"));
        verify(codes).deliverNoticeTo(eq("old@example.com"), anyString(), contains("new@example.com"));
        verify(audit).emailChanged(1L);
    }

    @Test
    void cancelClearsThePendingChangeWithoutTouchingTheAddress() {
        user.setPendingEmail("new@example.com");
        user.setEmailChangeCode("hashed-code");
        user.setEmailChangeExpiry(LocalDateTime.now().plusMinutes(5));
        when(users.findById(1L)).thenReturn(Optional.of(user));

        service.cancel(user);

        assertThat(user.getEmail()).isEqualTo("old@example.com");
        assertThat(user.getPendingEmail()).isNull();
        assertThat(user.getEmailChangeCode()).isNull();
        assertThat(user.getEmailChangeExpiry()).isNull();
        verify(users).save(user);
        verify(audit).emailChangeCancelled(1L);
    }
}
