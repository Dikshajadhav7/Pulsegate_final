package io.pulsegate.auth.repository;

import java.util.List;

import io.pulsegate.auth.dto.WorkspaceResponses;
import io.pulsegate.auth.model.Workspace;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface WorkspaceRepository extends JpaRepository<Workspace, Long> {

    @Query("""
            select new io.pulsegate.auth.dto.WorkspaceResponses$Summary(w.id, w.name, m.role)
            from WorkspaceMember m, Workspace w
            where w.id = m.id.workspaceId and m.id.userId = :userId
            order by w.name
            """)
    List<WorkspaceResponses.Summary> findSummariesForUser(long userId);
}
