package io.pulsegate.auth.service;

import java.util.List;

import io.pulsegate.auth.dto.WorkspaceResponses;
import io.pulsegate.auth.model.Workspace;
import io.pulsegate.auth.model.WorkspaceMember;
import io.pulsegate.auth.model.WorkspaceRole;
import io.pulsegate.auth.repository.WorkspaceMemberRepository;
import io.pulsegate.auth.repository.WorkspaceRepository;
import io.pulsegate.common.web.ApiException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WorkspaceService {

    private final WorkspaceRepository workspaceRepository;
    private final WorkspaceMemberRepository memberRepository;

    public WorkspaceService(WorkspaceRepository workspaceRepository, WorkspaceMemberRepository memberRepository) {
        this.workspaceRepository = workspaceRepository;
        this.memberRepository = memberRepository;
    }

    @Transactional
    public long create(String name, long ownerId) {
        Workspace workspace = workspaceRepository.save(new Workspace(name.trim(), ownerId));
        memberRepository.save(new WorkspaceMember(workspace.getId(), ownerId, WorkspaceRole.OWNER));
        return workspace.getId();
    }

    @Transactional(readOnly = true)
    public List<WorkspaceResponses.Summary> listForUser(long userId) {
        return workspaceRepository.findSummariesForUser(userId);
    }

    @Transactional(readOnly = true)
    public List<Long> workspaceIdsForUser(long userId) {
        return memberRepository.findWorkspaceIdsByUserId(userId);
    }

    @Transactional(readOnly = true)
    public List<WorkspaceResponses.Member> members(long workspaceId) {
        return memberRepository.findMembers(workspaceId);
    }

    /**
     * Reads membership from the database rather than the token so that a
     * removed member loses key-management rights immediately, not at token
     * expiry.
     */
    @Transactional(readOnly = true)
    public WorkspaceRole requireRole(long workspaceId, long userId) {
        return memberRepository.findRole(workspaceId, userId)
                .orElseThrow(() -> ApiException.forbidden("No access to workspace " + workspaceId));
    }
}
