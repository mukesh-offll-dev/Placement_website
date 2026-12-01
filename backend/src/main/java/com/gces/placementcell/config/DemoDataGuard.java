package com.gces.placementcell.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

/**
 * The last line of defence against demo accounts and sample data reaching a real system, even when
 * an initialisation switch is turned on by mistake.
 *
 * Demo data is refused when any production profile is active (no override exists), and also when the
 * database is not the in-memory or file H2 one used for local development, unless a developer opts in
 * explicitly with {@code app.demo-data.allow-external-db=true} on a non-production profile.
 */
@Slf4j
@Component
public class DemoDataGuard {

    private final Environment environment;
    private final String datasourceUrl;
    private final boolean allowExternalDb;

    public DemoDataGuard(Environment environment,
                         @Value("${spring.datasource.url:}") String datasourceUrl,
                         @Value("${app.demo-data.allow-external-db:false}") boolean allowExternalDb) {
        this.environment = environment;
        this.datasourceUrl = datasourceUrl == null ? "" : datasourceUrl;
        this.allowExternalDb = allowExternalDb;
    }

    /** True when it is safe to create demo data. Logs why when it is not. */
    public boolean allowed(String what) {
        if (environment.acceptsProfiles(Profiles.of("prod", "production"))) {
            log.warn("{} refused: demo data is never created under a production profile, whatever the settings say.", what);
            return false;
        }
        boolean localDatabase = datasourceUrl.startsWith("jdbc:h2:");
        if (!localDatabase && !allowExternalDb) {
            log.warn("{} refused: the database is not a local H2 one. Set app.demo-data.allow-external-db=true "
                    + "(never in production) if this really is a throw-away database.", what);
            return false;
        }
        return true;
    }
}
