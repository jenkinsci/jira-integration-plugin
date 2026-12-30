package org.marvelution.jji.security;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import jakarta.servlet.http.HttpServletRequest;

import org.marvelution.jji.Headers;
import org.marvelution.jji.synctoken.SyncTokenAuthenticator;

import org.apache.commons.lang3.StringUtils;

/**
 * The requests that the Jira Cloud and Data Center apps make to Jenkins with a sync token, and nothing else.
 * <p>
 * A sync token is signed with the shared secret of a Jira site and, once accepted, runs the request as {@code SYSTEM}, so
 * it is only accepted on the requests that need it:
 * <ul>
 *     <li>{@code GET api/json} of the instance, a job or a build, to synchronize jobs and builds;</li>
 *     <li>{@code GET queue/api/json} and {@code GET computer/api/json}, to show the build queue and the running builds;</li>
 *     <li>{@code GET} of the {@code ping.html} of the plugin, to detect the plugin and its version;</li>
 *     <li>{@code POST jji/unregister}, to remove the Jira site;</li>
 *     <li>{@code POST jji/build} of a job, to trigger a build.</li>
 * </ul>
 * The two {@code POST} endpoints are also the only ones excluded from the CSRF crumb check.
 * <p>
 * The whole path has to match. The match is done on the segments of the raw request URI, below the context path, as that is
 * what Stapler dispatches on.
 */
public final class SyncTokenPaths
{

    private static final String JOB = "job";
    private static final Pattern BUILD_NUMBER = Pattern.compile("\\d+");
    private static final Pattern ENCODED_SEPARATOR = Pattern.compile("%(2f|5c)", Pattern.CASE_INSENSITIVE);
    private static final List<String> API = List.of("api", "json");
    private static final List<String> BUILD = List.of("jji", "build");
    private static final List<String> UNREGISTER = List.of("jji", "unregister");
    private static final Set<List<String>> INSTANCE_READS = Set.of(API,
            List.of("queue", "api", "json"),
            List.of("computer", "api", "json"),
            List.of("plugin", "jira-integration", "ping.html"),
            // Older versions of the apps only look for the plugin by its former name
            List.of("plugin", "jenkins-jira-plugin", "ping.html"));

    private SyncTokenPaths()
    {
    }

    /**
     * Whether a sync token may authenticate the request as {@code SYSTEM}.
     */
    public static boolean allowsSyncTokenAuthentication(HttpServletRequest request)
    {
        return switch (request.getMethod())
        {
            case "GET" -> isRead(getPath(request));
            case "POST" -> isAction(getPath(request));
            default -> false;
        };
    }

    /**
     * Whether the request may skip the CSRF crumb check: it goes to one of our own endpoints and carries a sync token.
     * <p>
     * The {@link SyncTokenAuthenticationFilter} verifies the token after this check, and the endpoints only accept requests
     * that are authenticated by a sync token.
     */
    public static boolean isCrumbExempt(HttpServletRequest request)
    {
        return "POST".equals(request.getMethod()) && hasSyncToken(request) && isAction(getPath(request));
    }

    private static boolean hasSyncToken(HttpServletRequest request)
    {
        return StringUtils.isNotBlank(request.getHeader(Headers.SYNC_TOKEN)) ||
               StringUtils.isNotBlank(request.getHeader(SyncTokenAuthenticator.OLD_SYNC_TOKEN_HEADER_NAME));
    }

    private static boolean isRead(List<String> path)
    {
        if (INSTANCE_READS.contains(path))
        {
            return true;
        }
        List<String> belowJob = belowJob(path);
        if (belowJob.size() == 3 && BUILD_NUMBER.matcher(belowJob.get(0))
                .matches())
        {
            belowJob = belowJob.subList(1, 3);
        }
        return API.equals(belowJob);
    }

    private static boolean isAction(List<String> path)
    {
        return UNREGISTER.equals(path) || BUILD.equals(belowJob(path));
    }

    /**
     * The segments of the path of the request below the context path, without those of a single trailing slash. Other empty
     * segments are kept, and match nothing.
     */
    private static List<String> getPath(HttpServletRequest request)
    {
        String path = request.getRequestURI()
                .substring(request.getContextPath()
                        .length());
        // Stapler takes a backslash for a slash, and the container a semicolon for the start of a path parameter
        if (!path.startsWith("/") || StringUtils.containsAny(path, '\\', ';'))
        {
            return List.of();
        }
        return Arrays.asList(StringUtils.removeEnd(path.substring(1), "/")
                .split("/", -1));
    }

    /**
     * What comes after the job, which may be in any number of folders, or nothing if the path isn't that of a job.
     */
    private static List<String> belowJob(List<String> path)
    {
        int index = 0;
        while (index + 1 < path.size() && JOB.equals(path.get(index)) && isName(path.get(index + 1)))
        {
            index += 2;
        }
        return index == 0 ? List.of() : path.subList(index, path.size());
    }

    /**
     * Whether the raw segment can be the name of a job. The name of a branch can have an encoded slash in it, but as that is
     * part of the name it is encoded twice in the path: {@code feature%252Fname}.
     */
    private static boolean isName(String segment)
    {
        String dots = segment.toLowerCase(Locale.ENGLISH)
                .replace("%2e", ".");
        return !segment.isEmpty() && !".".equals(dots) && !"..".equals(dots) && !ENCODED_SEPARATOR.matcher(segment)
                .find();
    }
}
