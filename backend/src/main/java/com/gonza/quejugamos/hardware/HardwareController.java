package com.gonza.quejugamos.hardware;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** "Mi PC": la app la manda solo con permiso del usuario; se puede corregir a mano y borrar. */
@RestController
@Profile("web")
public class HardwareController {

    private final HardwareService hardware;

    public HardwareController(HardwareService hardware) {
        this.hardware = hardware;
    }

    /**
     * @param gpus      lo que informa la PC (hasta 4 placas)
     * @param chosenGpu una placa de {@code GET /api/v1/hardware/gpus}, si la deteccion se equivoco
     */
    public record HardwareInput(
            @Size(max = 4) List<@Size(max = 200) String> gpus,
            @Size(max = 200) String cpu,
            @Min(256) @Max(4_194_304) Integer ramMb,
            @Size(max = 160) String chosenGpu) {
    }

    @GetMapping("/api/v1/me/hardware")
    public ResponseEntity<HardwareService.View> get(@AuthenticationPrincipal Jwt jwt) {
        return hardware.get(userId(jwt)).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PutMapping("/api/v1/me/hardware")
    public HardwareService.View save(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody HardwareInput in) {
        return hardware.save(userId(jwt), in.gpus(), in.cpu(), in.ramMb(), in.chosenGpu());
    }

    @DeleteMapping("/api/v1/me/hardware")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal Jwt jwt) {
        hardware.delete(userId(jwt));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/api/v1/hardware/gpus")
    public List<GpuModel> catalog() {
        return hardware.catalog();
    }

    private static long userId(Jwt jwt) {
        return Long.parseLong(jwt.getSubject());
    }
}
