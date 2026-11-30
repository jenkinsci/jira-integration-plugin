package org.marvelution.jji.configuration;

import java.net.URI;

import org.marvelution.jji.Messages;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class JiraSitesMonitorTest
{

    @ParameterizedTest
    @CsvSource({"200,up",
                "-1,check",
                "401,credentials",
                "402,license",
                "404,recognised",
                "410,recognised",
                "500,unknown"})
    void testDescribe(
            int lastStatus,
            String expected)
    {
        JiraSite site = new JiraSite(URI.create("https://jira.example.com"));
        site.setLastStatus(lastStatus);

        assertThat(site.isEnabled()).isEqualTo(lastStatus == 200);
        assertThat(new JiraSitesMonitor().describe(site)).isEqualTo(switch (expected)
        {
            case "up" -> Messages.site_up_and_ready();
            case "check" -> Messages.site_check_failed();
            case "credentials" -> Messages.site_credentials_refused();
            case "license" -> Messages.site_license_issue();
            case "recognised" -> Messages.site_not_recognised();
            default -> Messages.site_status_unknown();
        });
    }
}
