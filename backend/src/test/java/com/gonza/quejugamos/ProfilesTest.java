package com.gonza.quejugamos;

import static org.assertj.core.api.Assertions.assertThat;

import com.gonza.quejugamos.ingestion.SyncWorker;
import com.gonza.quejugamos.support.IntegrationTestBase;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.context.WebApplicationContext;

/** El mismo JAR tiene que poder arrancar como API (web) o como proceso de fondo (worker). */
class ProfilesTest {

    @Nested
    @ActiveProfiles("web")
    class Web extends IntegrationTestBase {

        @Autowired
        ApplicationContext context;

        @Test
        void startsAsAWebAppWithoutTheWorker() {
            assertThat(context).isInstanceOf(WebApplicationContext.class);
            assertThat(context.getBeansOfType(SyncWorker.class)).isEmpty();
        }

        @Test
        void healthEndpointIsExposed() {
            assertThat(context.containsBean("healthEndpoint")).isTrue();
        }
    }

    @Nested
    @ActiveProfiles("worker")
    class Worker extends IntegrationTestBase {

        @Autowired
        ApplicationContext context;

        @Test
        void startsTheWorkerWithoutAWebServer() {
            assertThat(context.getBeansOfType(SyncWorker.class)).hasSize(1);
            assertThat(context.getEnvironment().getProperty("spring.main.web-application-type")).isEqualTo("none");
        }
    }
}
