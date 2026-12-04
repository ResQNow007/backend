package com.resqnow.incident.mapper;

import com.resqnow.incident.dto.response.RescueZoneResponse;
import com.resqnow.incident.dto.response.RescueZoneSummaryDto;
import com.resqnow.incident.entity.RescueZone;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.LineString;
import org.locationtech.jts.geom.LinearRing;
import org.locationtech.jts.geom.Polygon;
import org.locationtech.jts.geom.PrecisionModel;
import org.locationtech.jts.operation.valid.IsValidOp;
import org.locationtech.jts.operation.valid.TopologyValidationError;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

public final class RescueZoneMapper {

    public static final int WGS84_SRID = 4326;
    private static final GeometryFactory GEOMETRY_FACTORY =
        new GeometryFactory(new PrecisionModel(), WGS84_SRID);

    private RescueZoneMapper() {
    }

    /**
     * Converts and validates a GeoJSON Polygon into a JTS Polygon with SRID 4326.
     */
    public static Polygon toPolygon(JsonNode geoJson) {
        if (geoJson == null || geoJson.isNull() || !geoJson.isObject()) {
            throw new IllegalArgumentException("GeoJSON Polygon object is required");
        }

        String type = geoJson.path("type").asString("");
        if (!"Polygon".equals(type)) {
            throw new IllegalArgumentException("Geometry type must be 'Polygon'");
        }

        JsonNode coordinatesNode = geoJson.get("coordinates");
        if (coordinatesNode == null || !coordinatesNode.isArray() || coordinatesNode.isEmpty()) {
            throw new IllegalArgumentException("Polygon coordinates must be a non-empty array of rings");
        }

        LinearRing shell = parseLinearRing(coordinatesNode.get(0), "exterior");
        LinearRing[] holes = new LinearRing[Math.max(0, coordinatesNode.size() - 1)];
        for (int i = 1; i < coordinatesNode.size(); i++) {
            holes[i - 1] = parseLinearRing(coordinatesNode.get(i), "interior[" + (i - 1) + "]");
        }

        Polygon polygon = GEOMETRY_FACTORY.createPolygon(shell, holes);
        polygon.setSRID(WGS84_SRID);
        validatePolygon(polygon);
        return polygon;
    }

    public static JsonNode toGeoJson(Polygon polygon) {
        if (polygon == null || polygon.isEmpty()) {
            return null;
        }
        ObjectNode root = JsonNodeFactory.instance.objectNode();
        root.put("type", "Polygon");
        ArrayNode rings = root.putArray("coordinates");
        rings.add(ringToArray(polygon.getExteriorRing()));
        for (int i = 0; i < polygon.getNumInteriorRing(); i++) {
            rings.add(ringToArray(polygon.getInteriorRingN(i)));
        }
        return root;
    }

    public static RescueZoneResponse toResponse(RescueZone zone) {
        return new RescueZoneResponse(
            zone.getId(),
            zone.getName(),
            zone.getRiskLevel(),
            zone.getDescription(),
            zone.isActive(),
            zone.getCreatedAt(),
            zone.getUpdatedAt(),
            zone.getCreatedBy(),
            toGeoJson(zone.getGeom())
        );
    }

    public static RescueZoneSummaryDto toSummary(RescueZone zone) {
        return new RescueZoneSummaryDto(
            zone.getId(),
            zone.getName(),
            zone.getRiskLevel()
        );
    }

    private static LinearRing parseLinearRing(JsonNode ringNode, String ringName) {
        if (ringNode == null || !ringNode.isArray() || ringNode.size() < 4) {
            throw new IllegalArgumentException(
                "Polygon " + ringName + " ring must contain at least 4 coordinates"
            );
        }

        Coordinate[] coordinates = new Coordinate[ringNode.size()];
        for (int i = 0; i < ringNode.size(); i++) {
            JsonNode pointNode = ringNode.get(i);
            if (pointNode == null || !pointNode.isArray() || pointNode.size() < 2) {
                throw new IllegalArgumentException(
                    "Invalid coordinate at index " + i + " in " + ringName + " ring"
                );
            }
            JsonNode lonNode = pointNode.get(0);
            JsonNode latNode = pointNode.get(1);
            if (lonNode == null || !lonNode.isNumber() || latNode == null || !latNode.isNumber()) {
                throw new IllegalArgumentException(
                    "Coordinate values must be numbers at index " + i + " in " + ringName + " ring"
                );
            }

            double lon = lonNode.asDouble();
            double lat = latNode.asDouble();
            if (!Double.isFinite(lon) || !Double.isFinite(lat)) {
                throw new IllegalArgumentException("Coordinate values must be finite numbers");
            }
            if (lon < -180.0d || lon > 180.0d) {
                throw new IllegalArgumentException("Longitude must be between -180 and 180");
            }
            if (lat < -90.0d || lat > 90.0d) {
                throw new IllegalArgumentException("Latitude must be between -90 and 90");
            }

            coordinates[i] = new Coordinate(lon, lat);
        }

        Coordinate first = coordinates[0];
        Coordinate last = coordinates[coordinates.length - 1];
        if (Double.compare(first.x, last.x) != 0 || Double.compare(first.y, last.y) != 0) {
            throw new IllegalArgumentException(
                "Polygon " + ringName + " ring must be closed (first and last coordinates must match)"
            );
        }

        try {
            return GEOMETRY_FACTORY.createLinearRing(coordinates);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Invalid polygon ring: " + ex.getMessage(), ex);
        }
    }

    private static void validatePolygon(Polygon polygon) {
        if (polygon.isEmpty()) {
            throw new IllegalArgumentException("Polygon geometry must not be empty");
        }
        if (polygon.getSRID() != WGS84_SRID) {
            throw new IllegalArgumentException("Polygon SRID must be 4326");
        }
        IsValidOp validOp = new IsValidOp(polygon);
        if (!validOp.isValid()) {
            TopologyValidationError err = validOp.getValidationError();
            String reason = err != null ? err.getMessage() : "topology error";
            throw new IllegalArgumentException("Invalid polygon geometry: " + reason);
        }
        if (polygon.getArea() <= 0.0d) {
            throw new IllegalArgumentException("Polygon must delimit a non-zero area");
        }
    }

    private static ArrayNode ringToArray(LineString ring) {
        ArrayNode array = JsonNodeFactory.instance.arrayNode();
        Coordinate[] coords = ring.getCoordinates();
        for (Coordinate coord : coords) {
            ArrayNode pt = array.addArray();
            pt.add(coord.getX());
            pt.add(coord.getY());
        }
        return array;
    }
}
