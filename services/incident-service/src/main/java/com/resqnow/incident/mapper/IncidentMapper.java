package com.resqnow.incident.mapper;

import com.resqnow.incident.dto.response.IncidentResponderResponse;
import com.resqnow.incident.dto.response.IncidentResponse;
import com.resqnow.incident.entity.Incident;
import com.resqnow.incident.entity.IncidentResponder;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.PrecisionModel;

public final class IncidentMapper {

    private static final int WGS84_SRID = 4326;
    private static final GeometryFactory GEOMETRY_FACTORY =
        new GeometryFactory(new PrecisionModel(), WGS84_SRID);

    private IncidentMapper() {
    }

    /**
     * Creates a PostGIS-compatible JTS Point from latitude/longitude.
     * PostGIS POINT coordinates are ordered longitude (X) then latitude (Y).
     */
    public static Point toPoint(double latitude, double longitude) {
        Point point = GEOMETRY_FACTORY.createPoint(new Coordinate(longitude, latitude));
        point.setSRID(WGS84_SRID);
        return point;
    }

    public static IncidentResponse toResponse(Incident incident) {
        return new IncidentResponse(
            incident.getId(),
            incident.getUserId(),
            incident.getDescription(),
            incident.getLatitude(),
            incident.getLongitude(),
            incident.getStatus(),
            incident.getCreatedAt(),
            incident.getResolvedAt()
        );
    }

    public static IncidentResponderResponse toResponderResponse(IncidentResponder responder) {
        return new IncidentResponderResponse(
            responder.getResponderId(),
            responder.getStatus(),
            responder.getAcceptedAt(),
            responder.getArrivedAt()
        );
    }
}
