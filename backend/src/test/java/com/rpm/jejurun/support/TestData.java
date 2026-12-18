package com.rpm.jejurun.support;

import com.rpm.jejurun.config.properties.AppProperties;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * 테스트용 데이터 폴더. 저장소의 data/courses.sample.json(코스 3개)과 rpm.sample.json만 임시 폴더에 복사합니다.
 * data/courses.json(38개)을 넣지 않으므로 CourseRepository는 항상 샘플을 읽습니다.
 */
public final class TestData {

    /** gradle test는 backend 폴더에서 실행되므로 저장소의 data 폴더는 ../data */
    private static final Path REPO_DATA = Path.of("..", "data");
    private static Path dir;

    private TestData() {}

    public static synchronized Path dataDir() {
        if (dir == null) {
            try {
                dir = Files.createTempDirectory("jejurun-test-data");
                for (String name : new String[]{"courses.sample.json", "rpm.sample.json"}) {
                    Files.copy(REPO_DATA.resolve(name), dir.resolve(name), StandardCopyOption.REPLACE_EXISTING);
                }
                dir.toFile().deleteOnExit();
            } catch (IOException e) {
                throw new UncheckedIOException("테스트 데이터 준비 실패 (작업 폴더가 backend인지 확인)", e);
            }
        }
        return dir;
    }

    /** application.yml 기본값과 같은 설정에 데이터 폴더만 테스트용으로 바꾼 값 */
    public static AppProperties props() {
        return new AppProperties(
                "http://localhost:3000",
                dataDir().toString(),
                new AppProperties.Agent("test-model", 1000, 15),
                6.0,
                new AppProperties.PublicData(""),
                new AppProperties.Kakao(""));
    }
}
