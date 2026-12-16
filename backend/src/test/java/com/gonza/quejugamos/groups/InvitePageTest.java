package com.gonza.quejugamos.groups;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gonza.quejugamos.support.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

@AutoConfigureMockMvc
class InvitePageTest extends IntegrationTestBase {

    @Autowired
    MockMvc mvc;

    private String page(String url) throws Exception {
        return mvc.perform(get(url)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    @Test
    void theLinkOpensWithoutLoginAndPointsToTheAppAndTheInstaller() throws Exception {
        String html = page("/unirme/abc234?de=7");

        assertThat(html).contains("href=\"quejugamos://join/ABC234?de=7\"");
        assertThat(html).contains("https://github.com/Gonzxxr/quejugamos-releases/releases/latest");
        assertThat(html).contains("ABC234");
    }

    @Test
    void theLinkWorksWithoutWhoInvited() throws Exception {
        assertThat(page("/unirme/ABC234")).contains("href=\"quejugamos://join/ABC234\"");
    }

    @Test
    void aBadInviterIsDroppedInsteadOfCopiedIntoThePage() throws Exception {
        String html = page("/unirme/ABC234?de=%22%3E%3Cscript%3Ealert(1)%3C/script%3E");

        assertThat(html).contains("href=\"quejugamos://join/ABC234\"").doesNotContain("script>alert");
    }

    @Test
    void aCodeThatIsNotACodeNeverReachesThePage() throws Exception {
        // Con caracteres de HTML en el codigo, la capa de seguridad ni lo deja pasar (400) o sale la pagina "no sirve".
        String raw = mvc.perform(get("/unirme/%3Cscript%3Ex")).andReturn().getResponse().getContentAsString();
        assertThat(raw).doesNotContain("quejugamos://").doesNotContain("<script");
        assertThat(page("/unirme/ABC10O")).contains("Este link no sirve");
        assertThat(page("/unirme/ABCDEFGH")).contains("Este link no sirve");
    }

    @Test
    void thePageDoesNotSayWhetherARoomExists() throws Exception {
        // Mismo resultado para un codigo que nadie creo: no sirve para averiguar que salas hay.
        assertThat(page("/unirme/ZZZZZZ")).contains("quejugamos://join/ZZZZZZ");
    }

    @Test
    void thePageIsLockedDownAndNotCached() throws Exception {
        mvc.perform(get("/unirme/ABC234"))
                .andExpect(header().string("Content-Security-Policy", org.hamcrest.Matchers.startsWith("default-src 'none'")))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")));
    }
}
