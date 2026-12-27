package io.pulsegate.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Set;

import io.pulsegate.common.web.ApiException;
import org.junit.jupiter.api.Test;

class CallerIdentityTest {

    @Test
    void parsesWorkspaceHeaderToleratingWhitespaceAndEmptySegments() {
        assertThat(CallerIdentityArgumentResolver.parseWorkspaceIds(" 1, 2,,3 ")).containsExactlyInAnyOrder(1L, 2L, 3L);
        assertThat(CallerIdentityArgumentResolver.parseWorkspaceIds("")).isEmpty();
        assertThat(CallerIdentityArgumentResolver.parseWorkspaceIds(null)).isEmpty();
    }

    @Test
    void rejectsWorkspaceOutsideTheCallersMemberships() {
        CallerIdentity identity = new CallerIdentity(CallerIdentity.AuthType.USER, 1L, "a@b.c", null, Set.of(1L, 2L));

        identity.requireWorkspace(2L);
        assertThatThrownBy(() -> identity.requireWorkspace(3L)).isInstanceOf(ApiException.class);
    }

    @Test
    void apiKeysCannotPerformUserOnlyOperations() {
        CallerIdentity identity = new CallerIdentity(CallerIdentity.AuthType.API_KEY, null, null, 9L, Set.of(1L));

        assertThatThrownBy(identity::requireUserId).isInstanceOf(ApiException.class);
    }
}
