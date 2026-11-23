
package com.resqnow.auth.service;

import com.resqnow.auth.entity.User;
import com.resqnow.auth.enums.AccountStatus;
import com.resqnow.auth.exception.UnauthorizedOperationException;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;
import java.time.Instant;

@Service
@RequiredArgsConstructor
@Transactional
public class AccountManagementService {

    private final UserService userService;
    private final SessionService sessionService;

    public void suspendUser(UUID userId) {
        suspendUser(userId, null, null);
    }

    public void suspendUser(UUID userId, Instant suspendedUntil, String reason) {

        User user = userService.getUserEntityById(userId);

        if (user.getAccountStatus() != AccountStatus.ACTIVE) {
            throw new UnauthorizedOperationException(
                "Only active accounts can be suspended"
            );
        }

        user.setAccountStatus(AccountStatus.SUSPENDED);
        user.setSuspendedUntil(suspendedUntil);
        user.setSuspensionReason(reason);

        sessionService.revokeAllSessions(
            userId,
            "ACCOUNT_SUSPENDED"
        );
    }

    public void banUser(UUID userId) {

        User user = userService.getUserEntityById(userId);

        if (user.getAccountStatus() == AccountStatus.BANNED) {
            throw new UnauthorizedOperationException(
                "User is already banned"
            );
        }

        user.setAccountStatus(AccountStatus.BANNED);

        sessionService.revokeAllSessions(
            userId,
            "ACCOUNT_BANNED"
        );
    }

    public void reactivateUser(UUID userId) {

        User user = userService.getUserEntityById(userId);

        if (user.getAccountStatus() != AccountStatus.SUSPENDED) {
            throw new UnauthorizedOperationException(
                "Only suspended accounts can be reactivated"
            );
        }

        user.setAccountStatus(AccountStatus.ACTIVE);
        user.setSuspendedUntil(null);
        user.setSuspensionReason(null);
    }
}
