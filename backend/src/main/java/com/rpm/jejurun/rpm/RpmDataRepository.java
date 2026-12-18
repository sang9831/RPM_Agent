package com.rpm.jejurun.rpm;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;
import com.rpm.jejurun.config.properties.AppProperties;
import jakarta.annotation.PostConstruct;
import org.springframework.stereotype.Repository;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/** RPM 러닝 스테이션·장비 예시 데이터 (운영 정보 확정 전). */
@Repository
public class RpmDataRepository {

    /**
     * @param locationNote 좌표를 어떻게 정했는지 (확정 전 예시 위치 안내)
     * @param startRoutes  스테이션에서 출발해 돌아오는 왕복 구간 (#9)
     */
    public record Station(String id, String name, String address, double lat, double lng, List<String> services,
                          String locationNote, List<StartRoute> startRoutes) {}

    /**
     * 스테이션 출발 왕복 구간. entryKm(경로 위 진입점)에서 turnKm(반환점)까지 갔다가 돌아온다.
     * km는 코스 GPX 경로 시작점부터 잰 거리. cut_route에 스테이션 좌표·roundTrip으로 자른 결과와 같다.
     */
    public record StartRoute(String courseId, double distanceKm, double entryKm, double turnKm,
                             double turnLat, double turnLng, String note) {}

    public record GearItem(String id, String category, String name, String sizes) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record RpmFile(List<Station> stations, List<GearItem> gearCatalog, String contact) {}

    private final AppProperties props;
    private final JsonMapper mapper = JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();
    private RpmFile data;

    public RpmDataRepository(AppProperties props) {
        this.props = props;
    }

    @PostConstruct
    public void load() throws IOException {
        data = mapper.readValue(Path.of(props.dataDir(), "rpm.sample.json").toFile(), RpmFile.class);
    }

    public List<Station> stations() {
        return data.stations();
    }

    public List<GearItem> gearCatalog() {
        return data.gearCatalog();
    }

    public String contact() {
        return data.contact();
    }
}
