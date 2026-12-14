package com.gonza.quejugamos.hardware;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gonza.quejugamos.auth.TokenService;
import com.gonza.quejugamos.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@AutoConfigureMockMvc
class HardwareEndpointsTest extends IntegrationTestBase {

    @Autowired
    MockMvc mvc;

    @Autowired
    TokenService tokens;

    String bearer;

    static final String NOTEBOOK = """
            {"gpus": ["Mesa Intel(R) UHD Graphics 630 (CFL GT2)", "NVIDIA GeForce GTX 1650/PCIe/SSE2"],
             "cpu": "Intel(R) Core(TM) i7-9750H CPU @ 2.60GHz", "ramMb": 16384}
            """;

    @BeforeEach
    void setUp() {
        bearer = "Bearer " + tokens.issue(createUser("gonza")).accessToken();
    }

    private ResultActions putHardware(String json) throws Exception {
        return mvc.perform(put("/api/v1/me/hardware").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    @Test
    void withoutPermissionThereIsNoPc() throws Exception {
        mvc.perform(get("/api/v1/me/hardware").header("Authorization", bearer)).andExpect(status().isNoContent());
    }

    @Test
    void savingThePcUnderstandsItAndUsesTheDedicatedGpu() throws Exception {
        putHardware(NOTEBOOK)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gpuName").value("GTX 1650"))
                .andExpect(jsonPath("$.gpuTier").value(7))
                .andExpect(jsonPath("$.gpuManual").value(false))
                .andExpect(jsonPath("$.cpuTier").value(7))
                .andExpect(jsonPath("$.ramMb").value(16384))
                .andExpect(jsonPath("$.detectedGpus.length()").value(2));

        mvc.perform(get("/api/v1/me/hardware").header("Authorization", bearer)).andExpect(jsonPath("$.gpuName").value("GTX 1650"));
    }

    @Test
    void theGpuCanBeChosenByHandFromTheList() throws Exception {
        String chosen = GpuMatcher.standard().catalog().stream().filter(m -> m.tier() == 10 && m.vendor().equals("NVIDIA"))
                .findFirst().orElseThrow().name();

        putHardware(NOTEBOOK.replace("\"ramMb\": 16384", "\"ramMb\": 16384, \"chosenGpu\": \"" + chosen + "\""))
                .andExpect(jsonPath("$.gpuTier").value(10))
                .andExpect(jsonPath("$.gpuManual").value(true));
        putHardware(NOTEBOOK.replace("\"ramMb\": 16384", "\"ramMb\": 16384, \"chosenGpu\": \"Una que no existe\""))
                .andExpect(status().isBadRequest());
    }

    @Test
    void thePcCanBeForgotten() throws Exception {
        putHardware(NOTEBOOK);

        mvc.perform(delete("/api/v1/me/hardware").header("Authorization", bearer)).andExpect(status().isNoContent());

        mvc.perform(get("/api/v1/me/hardware").header("Authorization", bearer)).andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM user_hardware", Integer.class)).isZero();
    }

    @Test
    void absurdInputIsRejected() throws Exception {
        putHardware("{\"gpus\": [\"a\",\"b\",\"c\",\"d\",\"e\"]}").andExpect(status().isBadRequest());
        putHardware("{\"ramMb\": 1}").andExpect(status().isBadRequest());
        putHardware("{\"cpu\": \"" + "x".repeat(201) + "\"}").andExpect(status().isBadRequest());
    }

    @Test
    void theListOfGpusToChooseFromIsOrderedByLevel() throws Exception {
        mvc.perform(get("/api/v1/hardware/gpus").header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].tier").value(1))
                .andExpect(jsonPath("$[?(@.name =~ /.*1060.*/)]").isNotEmpty());
    }

    @Test
    void everyEndpointNeedsAToken() throws Exception {
        mvc.perform(get("/api/v1/me/hardware")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/hardware/gpus")).andExpect(status().isUnauthorized());
    }
}
