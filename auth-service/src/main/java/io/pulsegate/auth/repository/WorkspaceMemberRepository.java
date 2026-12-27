package io.pulsegate.auth.repository;

import java.util.List;
import java.util.Optional;

import io.pulsegate.auth.dto.WorkspaceResponses;
import io.pulsegate.auth.model.WorkspaceMember;
import io.pulsegate.auth.model.WorkspaceRole;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface WorkspaceMemberRepository extends JpaRepository<WorkspaceMember, WorkspaceMember.Id> {

    @Query("select m.id.workspaceId from WorkspaceMember m where m.id.userId = :userId order by m.id.workspaceId")
    List<Long> findWorkspaceIdsByUserId(long userId);

    @Query("select m.role from WorkspaceMember m where m.id.workspaceId = :workspaceId and m.id.userId = :userId")
    Optional<WorkspaceRole> findRole(long workspaceId, long userId);

    @Query("""
            select new io.pulsegate.auth.dto.WorkspaceResponses$Member(u.id, u.email, m.role)
            from WorkspaceMember m, User u
            where u.id = m.id.userId and m.id.workspaceId = :workspaceId
            order by u.email
            """)
    List<WorkspaceResponses.Member> findMembers(long workspaceId);
}
