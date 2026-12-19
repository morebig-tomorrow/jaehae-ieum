package com.example.jaehaeieum.allocation;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 농가 사이 이동 시간. 도로가 아니라 직선거리와 평균 속도로 계산한 가정값이다.
 *
 * @param averageSpeedKmh       평균 이동 속도
 * @param unknownTravelMinutes  한쪽이라도 좌표를 모를 때 쓰는 이동 시간
 */
@ConfigurationProperties("jaehae.allocation")
record TravelTime(double averageSpeedKmh, int unknownTravelMinutes) {

    private static final double EARTH_RADIUS_KM = 6371;

    TravelTime {
        if (!(averageSpeedKmh > 0) || unknownTravelMinutes < 0) {
            throw new IllegalArgumentException("평균 속도는 0보다 크고 이동 시간 가정값은 0 이상이어야 합니다.");
        }
    }

    int minutes(Point from, Point to) {
        if (from == null || to == null) {
            return unknownTravelMinutes;
        }
        double latitude = Math.toRadians(to.latitude() - from.latitude());
        double longitude = Math.toRadians(to.longitude() - from.longitude());
        double a = Math.pow(Math.sin(latitude / 2), 2) + Math.cos(Math.toRadians(from.latitude()))
                * Math.cos(Math.toRadians(to.latitude())) * Math.pow(Math.sin(longitude / 2), 2);
        double km = 2 * EARTH_RADIUS_KM * Math.asin(Math.sqrt(Math.min(1, a)));
        return (int) Math.ceil(km / averageSpeedKmh * 60);
    }

    record Point(double latitude, double longitude) {
        static Point of(Double latitude, Double longitude) {
            return latitude == null || longitude == null ? null : new Point(latitude, longitude);
        }
    }
}
