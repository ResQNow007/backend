package com.resqnow.incident.mapper;

import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Polygon;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RescueZoneMapperTest {

    private final ObjectMapper objectMapper = JsonMapper.builder().build();

    @Test
    void convertsValidClosedGeoJsonPolygonToSrid4326AndBack() throws Exception {
        String geoJson = """
            {
              "type": "Polygon",
              "coordinates": [[
                [-7.6200, 33.5800],
                [-7.6000, 33.5800],
                [-7.6000, 33.6000],
                [-7.6200, 33.6000],
                [-7.6200, 33.5800]
              ]]
            }
            """;

        Polygon polygon = RescueZoneMapper.toPolygon(objectMapper.readTree(geoJson));

        assertThat(polygon).isNotNull();
        assertThat(polygon.isEmpty()).isFalse();
        assertThat(polygon.isValid()).isTrue();
        assertThat(polygon.getSRID()).isEqualTo(4326);
        assertThat(polygon.getExteriorRing().isClosed()).isTrue();

        JsonNode back = RescueZoneMapper.toGeoJson(polygon);
        assertThat(back.path("type").asString()).isEqualTo("Polygon");
        assertThat(back.path("coordinates").get(0)).hasSize(5);
    }

    @Test
    void rejectsUnclosedPolygon() throws Exception {
        String unclosed = """
            {
              "type": "Polygon",
              "coordinates": [[
                [-7.62, 33.58],
                [-7.60, 33.58],
                [-7.60, 33.60],
                [-7.62, 33.60]
              ]]
            }
            """;

        assertThatThrownBy(() -> RescueZoneMapper.toPolygon(objectMapper.readTree(unclosed)))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("closed");
    }

    @Test
    void rejectsSelfIntersectingBowtiePolygon() throws Exception {
        String bowtie = """
            {
              "type": "Polygon",
              "coordinates": [[
                [0.0, 0.0],
                [2.0, 2.0],
                [2.0, 0.0],
                [0.0, 2.0],
                [0.0, 0.0]
              ]]
            }
            """;

        assertThatThrownBy(() -> RescueZoneMapper.toPolygon(objectMapper.readTree(bowtie)))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("Invalid polygon geometry");
    }

    @Test
    void rejectsOutOfBoundsCoordinates() throws Exception {
        String invalidLat = """
            {
              "type": "Polygon",
              "coordinates": [[
                [0.0, 95.0],
                [1.0, 95.0],
                [1.0, 96.0],
                [0.0, 95.0]
              ]]
            }
            """;

        assertThatThrownBy(() -> RescueZoneMapper.toPolygon(objectMapper.readTree(invalidLat)))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("Latitude");
    }
}
