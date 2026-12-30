package org.marvelution.jji.security;

import java.net.URI;

import org.marvelution.jji.AbstractTechnicalTest;
import org.marvelution.jji.configuration.JiraSite;
import org.marvelution.jji.synctoken.utils.SharedSecretGenerator;

import com.cloudbees.hudson.plugins.folder.Folder;
import hudson.model.FreeStyleProject;
import okhttp3.Credentials;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static hudson.security.Permission.READ;
import static jenkins.model.Jenkins.ADMINISTER;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests which requests to Jenkins a sync token authenticates, and which need a crumb.
 */
class SyncTokenScopeTest
        extends AbstractTechnicalTest
{
    private static final MediaType JSON = MediaType.get("application/json");

    private JiraSite site;

    @BeforeEach
    void setUpSite()
    {
        site = new JiraSite(URI.create("https://jira.example.com")).withIdentifier("jira")
                .withName("Jira")
                .withSharedSecret(SharedSecretGenerator.generate());
        injectSite(site);
    }

    private HttpUrl url(String path)
            throws java.io.IOException
    {
        return HttpUrl.get(jenkins.getURL()
                        .toExternalForm())
                .newBuilder()
                .addPathSegments(path)
                .build();
    }

    /** Other pages of Jenkins are not opened by a sync token. */
    @Test
    void signedRequestToAnotherPageIsRefused()
            throws Exception
    {
        for (String path : new String[]{"manage/", "manage/api/json/", "user/alice/api/json/"})
        {
            assertThat(execute(signTokenAuth(new Request.Builder().url(url(path))
                    .build(), site, jenkins.contextPath))).as(path)
                    .isEqualTo(403);
        }
        for (String path : new String[]{"manage/", "manage/jji/build/", "manage/jji/unregister/"})
        {
            assertThat(execute(signTokenAuth(new Request.Builder().url(url(path))
                    .post(RequestBody.create("{}", JSON))
                    .build(), site, jenkins.contextPath))).as(path)
                    .isEqualTo(403);
        }
    }

    /** Other pages need a crumb. */
    @Test
    void postToAnotherPageNeedsACrumb()
            throws Exception
    {
        authorizationStrategy.grant(ADMINISTER)
                .everywhere()
                .to(ALICE);
        for (String path : new String[]{"manage/", "manage/jji/build/", "manage/jji/unregister/"})
        {
            assertThat(execute(new Request.Builder().url(url(path))
                    .header("Authorization", Credentials.basic(ALICE, ALICE))
                    .post(RequestBody.create("{}", JSON))
                    .build())).as(path)
                    .isEqualTo(403);
        }
    }

    /** A build is triggered with a sync token and without a crumb. */
    @Test
    void signedBuildTriggerOnAJobIsAccepted()
            throws Exception
    {
        jenkins.createFreeStyleProject("Probe");
        Request request = signTokenAuth(new Request.Builder().url(url("job/Probe/jji/build/"))
                .post(RequestBody.create("{\"by\":\"jira\"}", JSON))
                .build(), site, jenkins.contextPath);

        try (Response response = httpClient.newCall(request)
                .execute())
        {
            assertThat(response.isSuccessful()).isTrue();
        }
    }

    /** Without a sync token, triggering a build needs a crumb. */
    @Test
    void unsignedBuildTriggerOnAJobNeedsACrumb()
            throws Exception
    {
        jenkins.createFreeStyleProject("Probe");
        Request request = new Request.Builder().url(url("job/Probe/jji/build/"))
                .post(RequestBody.create("{\"by\":\"jira\"}", JSON))
                .build();

        try (Response response = httpClient.newCall(request)
                .execute())
        {
            assertThat(response.code()).isEqualTo(403);
        }
    }

    /** The details of a job. */
    @Test
    void signedApiJsonReadIsAuthenticated()
            throws Exception
    {
        FreeStyleProject project = jenkins.createFreeStyleProject("Probe");
        HttpUrl url = HttpUrl.get(project.getAbsoluteUrl())
                .newBuilder()
                .addPathSegments("api/json")
                .build();

        try (Response response = httpClient.newCall(signTokenAuth(new Request.Builder().url(url)
                .build(), site, jenkins.contextPath))
                .execute())
        {
            assertThat(response.isSuccessful()).isTrue();
        }
    }

    /** The build queue and the executors, which Jira Cloud shows live. */
    @Test
    void signedQueueAndComputerReadsAreAuthenticated()
            throws Exception
    {
        for (String path : new String[]{"api/json/", "queue/api/json/", "computer/api/json/", "plugin/jira-integration/ping.html"})
        {
            Request request = new Request.Builder().url(url(path))
                    .build();
            assertThat(execute(request)).as("unsigned %s", path)
                    .isEqualTo(403);
            assertThat(execute(signTokenAuth(request, site, jenkins.contextPath))).as("signed %s", path)
                    .isEqualTo(200);
        }
    }

    /** A job and its builds in nested folders, with the name of a branch as Jenkins encodes it. */
    @Test
    void signedRequestsToAJobInFoldersAreAuthenticated()
            throws Exception
    {
        Folder folder = jenkins.createProject(Folder.class, "My Folder")
                .createProject(Folder.class, "sub");
        // Only multibranch projects may use such a name, so add the job the way they do
        FreeStyleProject project = folder.add(new FreeStyleProject(folder, "feature%2FABC-1"), "feature%2FABC-1");
        project.onCreatedFromScratch();
        project.save();
        jenkins.buildAndAssertSuccess(project);
        assertThat(project.getAbsoluteUrl()).endsWith("/job/My%20Folder/job/sub/job/feature%252FABC-1/");

        for (String path : new String[]{"api/json/", "1/api/json/"})
        {
            Request request = new Request.Builder().url(project.getAbsoluteUrl() + path)
                    .build();
            assertThat(execute(request)).isNotEqualTo(200);
            assertThat(execute(signTokenAuth(request, site, jenkins.contextPath))).as(path)
                    .isEqualTo(200);
        }
        assertThat(execute(signTokenAuth(new Request.Builder().url(project.getAbsoluteUrl() + "jji/build/")
                .post(RequestBody.create("{\"by\":\"jira\"}", JSON))
                .build(), site, jenkins.contextPath))).isEqualTo(201);
        jenkins.waitUntilNoActivity();
        assertThat(project.getLastBuild()
                .getNumber()).isEqualTo(2);
    }

    /** The site is removed from Jira. */
    @Test
    void signedUnregisterRemovesTheSite()
            throws Exception
    {
        assertThat(execute(signTokenAuth(new Request.Builder().url(url("jji/unregister/"))
                .post(RequestBody.create("{\"url\":\"https://jira.example.com\"}", JSON))
                .build(), site, jenkins.contextPath))).isEqualTo(200);
        assertThat(sitesConfiguration.findSite(site.getIdentifier())).isEmpty();
    }

    /** An invalid sync token is refused, whoever sends it. */
    @Test
    void invalidSyncTokenIsRefusedByTheEndpoints()
            throws Exception
    {
        authorizationStrategy.grant(ADMINISTER)
                .everywhere()
                .to(ALICE);
        FreeStyleProject project = jenkins.createFreeStyleProject("Probe");
        for (String path : new String[]{"job/Probe/jji/build/", "jji/unregister/"})
        {
            Request request = new Request.Builder().url(url(path))
                    .header("Authorization", Credentials.basic(ALICE, ALICE))
                    .post(RequestBody.create("{\"by\":\"jira\",\"url\":\"https://jira.example.com\"}", JSON))
                    .build();
            assertThat(execute(request.newBuilder()
                    .header("X-Sync-Token", "not-a-token")
                    .build())).as("garbage on %s", path)
                    .isEqualTo(403);
            assertThat(execute(signTokenAuth(request, site.getIdentifier(), SharedSecretGenerator.generate(), jenkins.contextPath))).as(
                            "wrong secret on %s",
                            path)
                    .isEqualTo(403);
            assertThat(execute(signTokenAuth(request, "unknown", SharedSecretGenerator.generate(), jenkins.contextPath))).as(
                            "unknown site on %s",
                            path)
                    .isEqualTo(403);
        }
        jenkins.waitUntilNoActivity();
        assertThat(project.getLastBuild()).isNull();
        assertThat(sitesConfiguration.findSite(site.getIdentifier())).isPresent();
    }

    /** A sync token doesn't take away what the user who sends it may do, nor add to it. */
    @Test
    void syncTokenElsewhereLeavesTheUserAsIs()
            throws Exception
    {
        authorizationStrategy.grant(READ)
                .everywhere()
                .to(ALICE);
        Request.Builder asAlice = new Request.Builder().header("Authorization", Credentials.basic(ALICE, ALICE));

        assertThat(execute(signTokenAuth(asAlice.url(url("whoAmI/api/json"))
                .build(), site, jenkins.contextPath))).isEqualTo(200);
        assertThat(execute(signTokenAuth(asAlice.url(url("manage/"))
                .build(), site, jenkins.contextPath))).isEqualTo(403);
    }

    private int execute(Request request)
            throws java.io.IOException
    {
        try (Response response = httpClient.newCall(request)
                .execute())
        {
            return response.code();
        }
    }
}
