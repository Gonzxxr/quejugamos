package com.gonza.quejugamos.groups;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.gonza.quejugamos.recommendation.RecommendationFilters.Mode;
import com.gonza.quejugamos.recommendation.RecommendationFilters.Ownership;
import com.gonza.quejugamos.recommendation.RecommendationRequest;
import com.gonza.quejugamos.recommendation.Style;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.List;

/** Los filtros que comparte la sala (D-47). Lo que no viene queda en su valor por defecto. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record RoomFilters(
        Mode mode,
        boolean freeOnly,
        @PositiveOrZero @Max(100_000_000) Long maxPriceArs,
        boolean runsOnly,
        @Size(max = RecommendationRequest.MAX_STYLES) List<Style> styles,
        Ownership ownership) {

    public RoomFilters {
        mode = mode == null ? Mode.ANY : mode;
        styles = styles == null ? List.of() : styles.stream().distinct().toList();
        ownership = ownership == null ? Ownership.NEW : ownership;
    }
}
