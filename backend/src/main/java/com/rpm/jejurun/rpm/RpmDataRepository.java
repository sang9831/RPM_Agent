package com.rpm.jejurun.rpm;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rpm.jejurun.config.AppProperties;
import jakarta.annotation.PostConstruct;
import org.springframework.stereotype.Repository;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/** RPM 러닝 스테이션·장비 예시 데이터 (운영 정보 확정 전). */
@Repository
public class RpmDataRepository {

    public record Station(String id, String name, String address, double lat, double lng, List<String> services) {}

    public record GearItem(String id, String category, String name, String sizes) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record RpmFile(List<Station> stations, List<GearItem> gearCatalog, String contact) {}

    private final AppProperties props;
    private final ObjectMapper mapper = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    private RpmFile data;

    public RpmDataRepository(AppProperties props) {
        this.props = props;
    }

    @PostConstruct
    void load() throws IOException {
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
