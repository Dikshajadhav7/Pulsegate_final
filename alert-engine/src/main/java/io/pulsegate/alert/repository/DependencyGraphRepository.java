package io.pulsegate.alert.repository;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.RedisOperations;
import org.springframework.data.redis.core.SessionCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

/**
 * Endpoint dependencies as Redis sets: for each endpoint, the endpoints it
 * depends on. Kept in Redis because it is read on every alert that fires and
 * is cheap to rebuild from the console if lost. Keys are scoped by
 * workspace, so one workspace's graph can never name another's endpoints.
 *
 * <p>Layout: {@code pulsegate:deps:{workspace}:{endpoint}} holds the
 * upstream ids; {@code pulsegate:deps:{workspace}} indexes the endpoints
 * that have any, for listing the graph without a key scan.
 */
@Repository
public class DependencyGraphRepository {

    private static final String PREFIX = "pulsegate:deps:";

    private final StringRedisTemplate redis;

    public DependencyGraphRepository(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public Set<Long> upstreamOf(long workspaceId, long endpointId) {
        return toIds(redis.opsForSet().members(edgeKey(workspaceId, endpointId)));
    }

    public Map<Long, Set<Long>> graph(long workspaceId) {
        Map<Long, Set<Long>> graph = new HashMap<>();
        for (Long endpointId : toIds(redis.opsForSet().members(indexKey(workspaceId)))) {
            Set<Long> upstream = upstreamOf(workspaceId, endpointId);
            if (!upstream.isEmpty()) {
                graph.put(endpointId, upstream);
            }
        }
        return graph;
    }

    /** Replaces the endpoint's upstream set in one MULTI, so readers never see it half-written. */
    public void replace(long workspaceId, long endpointId, Collection<Long> upstream) {
        String edgeKey = edgeKey(workspaceId, endpointId);
        String indexKey = indexKey(workspaceId);
        String[] members = upstream.stream().map(String::valueOf).toArray(String[]::new);
        redis.execute(new SessionCallback<Object>() {
            @Override
            @SuppressWarnings("unchecked")
            public Object execute(RedisOperations operations) throws DataAccessException {
                operations.multi();
                operations.delete(edgeKey);
                if (members.length == 0) {
                    operations.opsForSet().remove(indexKey, String.valueOf(endpointId));
                } else {
                    operations.opsForSet().add(edgeKey, members);
                    operations.opsForSet().add(indexKey, String.valueOf(endpointId));
                }
                return operations.exec();
            }
        });
    }

    private static Set<Long> toIds(Set<String> members) {
        if (members == null) {
            return Set.of();
        }
        return members.stream().map(Long::valueOf).collect(Collectors.toUnmodifiableSet());
    }

    private static String edgeKey(long workspaceId, long endpointId) {
        return PREFIX + workspaceId + ":" + endpointId;
    }

    private static String indexKey(long workspaceId) {
        return PREFIX + workspaceId;
    }
}
