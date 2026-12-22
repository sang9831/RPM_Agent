package com.rpm.jejurun.agent.service;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 안전 표현 원칙 (RPM 요청) — AI가 쓴 글을 금지 표현 목록으로 한 번 더 검사합니다.
 * 걸리면 AgentService가 한 번 다시 써 달라고 요청하고, 또 걸리면 대체 문구로 바꿉니다 (#23).
 * 추천 이유에는 숫자도 쓰지 않습니다. 숫자는 화면이 도구 결과로 채웁니다.
 */
@Component
public class SafetyGuard {

    /** 띄어쓰기는 무시하고 비교하므로 공백 없이 적습니다. */
    private static final List<String> FORBIDDEN = List.of(
            "차가거의없어안전",
            "차가거의없어서안전",
            "차가없어안전",
            "시원하게달려",
            "밤에달리기좋은",
            "밤에달려",
            "야경을보며달려",
            "야경보며달려",
            "혼자달려",
            "호젓한숲길을혼자",
            "바위위를달리며",
            "누구나쉽게",
            "완전히안전",
            "완전안전",
            "제일안전",
            "가장안전한",
            "안전한코스"
    );

    /**
     * "차가 없는 길", "차량 통행이 거의 없어요"처럼 차가 없거나 적다고 단정하는 말 (공백 없이 비교).
     * 차도 정보는 OSM의 큰 도로만 담고 있어 표시가 없어도 차가 다닐 수 있습니다.
     * "차가 없다고 보장할 수 없어요"나 "차 없는 길을 원하셨는데"는 단정이 아니라 통과시킵니다.
     */
    private static final Pattern NO_CAR = Pattern.compile(
            "(?<![주기조열])(?:차|차량|차도|자동차)(?:통행)?(?:구간)?(?:이|가|은|는|도)?(?:거의|전혀|잘|많이)?"
                    + "(?:없는|없어|없이|없고|없습|없다|안다[니녀]|다니지않|적은|적어|적고|적습|드물|드문)"
                    + "(?!.{0,12}(?:보장|단정|장담|확신|원하|찾으시|찾으셨|말할수없|말씀드릴수없|확인된정보는없|확인되지않|확인하지못))");

    /** 숫자 + 단위. "7km", "9 m/s", "12℃", "30%", "45분" */
    private static final Pattern NUMBER_WITH_UNIT =
            Pattern.compile("\\d+(?:\\.\\d+)?\\s*(?:m/s|㎧|km|㎞|℃|°C?|%|분|시간|m(?![a-zA-Z]))");

    private static final String FALLBACK =
            "오늘 조건에 맞는 코스예요. 주의할 점을 확인하고 해가 지기 전에 마칠 수 있도록 출발 시간을 정해 주세요.";

    /** 다시 쓰라고 요청할 때 함께 보내는 대신 쓰는 표현 (기획서 안전 표현 원칙 표) */
    public static final String REWRITE_HINT = """
            대신 이렇게 써: 차도 옆 구간은 "일부 구간은 차량이 다니는 도로 옆을 지나요", \
            차도 표시가 없는 코스는 "차가 다닐 수 있으니 주변을 살펴 주세요", \
            야간·해 질 녘은 "해가 지기 전에 마칠 수 있도록 출발 시간을 정해 주세요", \
            숲길은 "숲이 일찍 어두워지니 늦은 오후에는 들어가지 않는 것이 좋아요", \
            바위 구간은 "바윗길은 미끄러울 수 있어 걸어서 지나가세요", \
            난이도는 "평탄한 구간이 많아요"처럼 사실로만.""";

    public boolean isSafe(String text) {
        return forbiddenFound(text).isEmpty();
    }

    /** 글에서 발견된 금지 표현 (띄어쓰기 무시) */
    public List<String> forbiddenFound(String text) {
        if (text == null) return List.of();
        String compact = text.replaceAll("\\s+", "");
        List<String> found = new ArrayList<>(FORBIDDEN.stream().filter(compact::contains).toList());
        Matcher noCar = NO_CAR.matcher(compact);
        if (noCar.find()) found.add(noCar.group());
        return found;
    }

    public boolean hasNumber(String text) {
        return text != null && NUMBER_WITH_UNIT.matcher(text).find();
    }

    public String sanitize(String text) {
        return isSafe(text) ? text : FALLBACK;
    }

    /** 추천 이유용: 금지 표현이나 숫자가 있으면 숫자 없는 대체 문구로 */
    public String sanitizeReason(String text) {
        return isSafe(text) && !hasNumber(text) ? text : FALLBACK;
    }
}
