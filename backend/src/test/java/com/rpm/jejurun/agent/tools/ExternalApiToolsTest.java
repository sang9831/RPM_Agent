package com.rpm.jejurun.agent.tools;

import com.rpm.jejurun.place.PlaceSearchService;
import com.rpm.jejurun.weather.service.SunTimesService;
import com.rpm.jejurun.weather.service.WeatherService;
import com.rpm.jejurun.weather.service.WeatherWarningService;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

/**
 * 외부 API를 쓰는 도구 3개의 입력 전달과 결과 합치기 (#19). 서비스는 mock.
 * 실제 API 응답을 읽는 테스트는 PlaceSearchServiceTest, WeatherServiceTest, WeatherWarningServiceTest, SunTimesServiceTest에 있음.
 */
class ExternalApiToolsTest {

    final PlaceSearchService places = mock(PlaceSearchService.class);
    final WeatherService weather = mock(WeatherService.class);
    final WeatherWarningService warnings = mock(WeatherWarningService.class);
    final SunTimesService sun = mock(SunTimesService.class);

    @SuppressWarnings("unchecked")
    static Map<String, Object> map(Object out) {
        return (Map<String, Object>) out;
    }

    @Test
    void 장소_검색은_이름을_넘기고_결과를_그대로_돌려준다() {
        Map<String, Object> outside = Map.of("found", false, "outsideJeju", true);
        when(places.geocode("해운대")).thenReturn(outside);
        assertThat(new GeocodePlaceTool(places).execute(Map.of("query", "해운대"))).isEqualTo(outside);
    }

    @Test
    void 장소_이름이_없으면_빈_이름으로_찾는다() {
        new GeocodePlaceTool(places).execute(Map.of());
        verify(places).geocode("");
    }

    @Test
    void 날씨에_특보를_합치고_특보가_예보의_warning을_덮는다() {
        when(weather.forecast(33.5, 126.5, "2026-12-18T07:00"))
                .thenReturn(Map.of("forecastAvailable", true, "windMs", 12.0, "warning", false));
        when(warnings.check(33.5, 126.5, "2026-12-18T07:00")).thenReturn(Map.of("warning", true, "warningType", "강풍주의보"));

        assertThat(map(new GetWeatherTool(weather, warnings).execute(Map.of("lat", 33.5, "lng", 126.5, "datetime", "2026-12-18T07:00"))))
                .containsEntry("windMs", 12.0).containsEntry("warning", true).containsEntry("warningType", "강풍주의보");
    }

    @Test
    void 예보가_없어도_특보는_확인한다() {
        when(weather.forecast(33.5, 126.5, "2026-12-30T07:00")).thenReturn(Map.of("forecastAvailable", false, "warning", false));
        when(warnings.check(33.5, 126.5, "2026-12-30T07:00")).thenReturn(Map.of("warning", true));

        assertThat(map(new GetWeatherTool(weather, warnings).execute(Map.of("lat", 33.5, "lng", 126.5, "datetime", "2026-12-30T07:00"))))
                .containsEntry("forecastAvailable", false).containsEntry("warning", true);
    }

    @Test
    void 일출_일몰은_위치가_없으면_null로_넘겨_제주시_기준() {
        Map<String, Object> times = Map.of("sunrise", "07:31", "sunset", "17:28");
        when(sun.sunTimes("2026-12-18", null, null)).thenReturn(times);
        when(sun.sunTimes("2026-12-18", 33.2, 126.5)).thenReturn(Map.of("sunrise", "07:29"));

        GetSunTimesTool tool = new GetSunTimesTool(sun);
        assertThat(tool.execute(Map.of("date", "2026-12-18"))).isEqualTo(times);
        assertThat(map(tool.execute(Map.of("date", "2026-12-18", "lat", 33.2, "lng", 126.5)))).containsEntry("sunrise", "07:29");
    }
}
