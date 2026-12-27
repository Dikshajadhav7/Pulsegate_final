package io.pulsegate.common.security;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

import io.pulsegate.common.web.ApiException;
import org.springframework.core.MethodParameter;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

/**
 * Header names match those written by the gateway's JwtAuthFilter; the
 * gateway strips client-supplied copies, which is what makes trusting them
 * here safe.
 */
public class CallerIdentityArgumentResolver implements HandlerMethodArgumentResolver {

    public static final String AUTH_TYPE = "X-Auth-Type";
    public static final String USER_ID = "X-User-Id";
    public static final String USER_EMAIL = "X-User-Email";
    public static final String API_KEY_ID = "X-Api-Key-Id";
    public static final String WORKSPACE_IDS = "X-Workspace-Ids";

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return CallerIdentity.class.equals(parameter.getParameterType());
    }

    @Override
    public CallerIdentity resolveArgument(
            MethodParameter parameter,
            ModelAndViewContainer mavContainer,
            NativeWebRequest webRequest,
            WebDataBinderFactory binderFactory) {
        String authType = webRequest.getHeader(AUTH_TYPE);
        if (!StringUtils.hasText(authType)) {
            throw ApiException.unauthorized("Missing caller identity");
        }
        try {
            return new CallerIdentity(
                    CallerIdentity.AuthType.valueOf(authType),
                    parseLong(webRequest.getHeader(USER_ID)),
                    webRequest.getHeader(USER_EMAIL),
                    parseLong(webRequest.getHeader(API_KEY_ID)),
                    parseWorkspaceIds(webRequest.getHeader(WORKSPACE_IDS)));
        } catch (IllegalArgumentException exception) {
            throw ApiException.unauthorized("Malformed caller identity");
        }
    }

    private static Long parseLong(String value) {
        return StringUtils.hasText(value) ? Long.valueOf(value.trim()) : null;
    }

    static Set<Long> parseWorkspaceIds(String header) {
        if (!StringUtils.hasText(header)) {
            return Set.of();
        }
        return Arrays.stream(header.split(","))
                .map(String::trim)
                .filter(StringUtils::hasText)
                .map(Long::valueOf)
                .collect(Collectors.toUnmodifiableSet());
    }
}
