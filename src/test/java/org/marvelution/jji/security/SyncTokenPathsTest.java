package org.marvelution.jji.security;

import java.lang.reflect.Proxy;
import jakarta.servlet.http.HttpServletRequest;

import org.marvelution.jji.Headers;
import org.marvelution.jji.synctoken.SyncTokenAuthenticator;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class SyncTokenPathsTest
{

    @ParameterizedTest
    @ValueSource(strings = {"/api/json/",
            "/api/json",
            "/queue/api/json/",
            "/computer/api/json/",
            "/plugin/jira-integration/ping.html",
            "/plugin/jenkins-jira-plugin/ping.html",
            "/job/Test/api/json/",
            "/job/Test/12/api/json/",
            "/job/My%20Job/api/json/",
            "/job/folder/job/sub/job/Test/api/json/",
            "/job/folder/job/branches/job/feature%252FABC-1/7/api/json/",
            "/job/job/job/job/api/json/",
            "/job/api/api/json/",
            "/job/12/api/json/"})
    void testReads(String path)
    {
        for (String contextPath : new String[]{"", "/jenkins", "/tools/jenkins"})
        {
            assertThat(allows("GET", contextPath, path)).isTrue();
            assertThat(allows("POST", contextPath, path)).isFalse();
            assertThat(exempt("POST", contextPath, path, Headers.SYNC_TOKEN)).isFalse();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"/jji/unregister/",
            "/jji/unregister",
            "/job/Test/jji/build/",
            "/job/Test/jji/build",
            "/job/folder/job/sub/job/My%20Job/jji/build/",
            "/job/folder/job/branches/job/feature%252FABC-1/jji/build/"})
    void testActions(String path)
    {
        for (String contextPath : new String[]{"", "/jenkins", "/tools/jenkins"})
        {
            assertThat(allows("POST", contextPath, path)).isTrue();
            assertThat(allows("GET", contextPath, path)).isFalse();
            assertThat(exempt("POST", contextPath, path, Headers.SYNC_TOKEN)).isTrue();
            assertThat(exempt("POST", contextPath, path, SyncTokenAuthenticator.OLD_SYNC_TOKEN_HEADER_NAME)).isTrue();
            assertThat(exempt("POST", contextPath, path, null)).isFalse();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"",
            "/",
            "/manage/",
            "/other/jji/build/",
            "/other/jji/unregister/",
            "/other/api/json/",
            "/other/job/Test/jji/build/",
            "/jji/",
            "/jji/register/",
            "/jji/build/",
            "/jji/submit/",
            "/manage/jji/unregister/",
            "/jji/unregister/more",
            "/crumbIssuer/api/json/",
            "/api/xml/",
            "/api/json/more",
            "/user/admin/api/json/",
            "/credentials/api/json/",
            "/computer/(built-in)/api/json/",
            "/computer/agent/other/jji/build/",
            "/queue/cancelItem",
            "/plugin/jira-integration/",
            "/plugin/other/ping.html",
            "/job/",
            "/job/Test/",
            "/job/Test/config.xml",
            "/job/Test/other",
            "/job/Test/other/jji/build/",
            "/job/Test/other/api/json/",
            "/job/Test/12/jji/build/",
            "/job/Test/12/other/api/json/",
            "/job/Test/lastBuild/api/json/",
            "/job/Test/ws/api/json/",
            "/job/Test/jji/build/more",
            "/job/Test/view/All/job/Other/api/json/",
            "/job//jji/build/",
            "//jji/unregister/",
            "/jji/unregister//",
            // Paths that are not in their plain form
            "/job/../other/job/Test/jji/build/",
            "/job/../jji/build/",
            "/job/./jji/build/",
            "/job/%2e%2E/jji/build/",
            "/job/.%2e/jji/build/",
            "/job/Test%2Fjob/jji/build/",
            "/job/Test%2fother/jji/build/",
            "/job/Test%5Cother/jji/build/",
            "/job/Test\\other/jji/build/",
            "/job/Test;a=b/jji/build/",
            "/other;/job/Test/jji/build/",
            "/%6aji/unregister/"})
    void testAnythingElse(String path)
    {
        for (String contextPath : new String[]{"", "/jenkins"})
        {
            assertThat(allows("GET", contextPath, path)).isFalse();
            assertThat(allows("POST", contextPath, path)).isFalse();
            assertThat(exempt("POST", contextPath, path, Headers.SYNC_TOKEN)).isFalse();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"HEAD", "PUT", "DELETE", "OPTIONS", "get", "post"})
    void testOtherMethods(String method)
    {
        assertThat(allows(method, "", "/api/json/")).isFalse();
        assertThat(allows(method, "", "/jji/unregister/")).isFalse();
        assertThat(exempt(method, "", "/jji/unregister/", Headers.SYNC_TOKEN)).isFalse();
    }

    private static boolean allows(
            String method,
            String contextPath,
            String path)
    {
        return SyncTokenPaths.allowsSyncTokenAuthentication(request(method, contextPath, path, null));
    }

    private static boolean exempt(
            String method,
            String contextPath,
            String path,
            String header)
    {
        return SyncTokenPaths.isCrumbExempt(request(method, contextPath, path, header));
    }

    private static HttpServletRequest request(
            String method,
            String contextPath,
            String path,
            String tokenHeader)
    {
        return (HttpServletRequest) Proxy.newProxyInstance(SyncTokenPathsTest.class.getClassLoader(),
                new Class<?>[]{HttpServletRequest.class},
                (proxy, invoked, args) -> switch (invoked.getName())
                {
                    case "getMethod" -> method;
                    case "getContextPath" -> contextPath;
                    case "getRequestURI" -> contextPath + path;
                    case "getHeader" -> args[0].equals(tokenHeader) ? "token" : null;
                    default -> throw new UnsupportedOperationException(invoked.getName());
                });
    }
}
