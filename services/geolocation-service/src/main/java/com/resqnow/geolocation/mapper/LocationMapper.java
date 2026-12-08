package com.resqnow.geolocation.mapper;

import com.resqnow.geolocation.dto.response.AvailabilityResponse;
import com.resqnow.geolocation.dto.response.LocationResponse;
import com.resqnow.geolocation.dto.response.NearbyResponderResponse;
import com.resqnow.geolocation.entity.ResponderAvailability;
import com.resqnow.geolocation.entity.UserLocation;
import com.resqnow.geolocation.model.NearbyResponderProjection;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.PrecisionModel;
import org.locationtech.jts.geom.Point;

public final class LocationMapper {

    private static final int WGS84_SRID = 4326;
    private static final GeometryFactory GEOMETRY_FACTORY = new GeometryFactory(new PrecisionModel(), WGS84_SRID);

    private LocationMapper() {
    }

    /** PostGIS POINT coordinates are ordered longitude then latitude. */
    public static Point toPoint(double latitude, double longitude) {
        Point point = GEOMETRY_FACTORY.createPoint(new Coordinate(longitude, latitude));
        point.setSRID(WGS84_SRID);
        return point;
    }

    public static LocationResponse toLocationResponse(UserLocation location) {
        return new LocationResponse(
            location.getUserId(),
            location.getLocation().getY(),
            location.getLocation().getX(),
            location.getAccuracy(),
            location.getUpdatedAt()
        );
    }

    public static AvailabilityResponse toAvailabilityResponse(ResponderAvailability availability) {
        return new AvailabilityResponse(
            availability.getResponderId(),
            availability.isAvailable(),
            availability.getUpdatedAt()
        );
    }

    public static NearbyResponderResponse toNearbyResponderResponse(NearbyResponderProjection projection) {
        return new NearbyResponderResponse(
            projection.getResponderId(),
            projection.getDistanceMeters(),
            projection.getLatitude(),
            projection.getLongitude()
        );
    }
}
