/**
 * 제주 러닝 코스 설문 — 가상 응답 50개 자동 제출 (Google Apps Script)
 *
 * 쓰는 법
 *   1. 구글폼 편집 화면 ⋮ 메뉴 > 스크립트 편집기(Apps Script)를 엽니다.
 *   2. 이 파일 내용을 Code.gs에 통째로 붙여 넣고 저장합니다.
 *   3. 폼이 비어 있으면 buildSurveyForm 을 먼저 실행해 설문 문항을 만듭니다.
 *   4. 위쪽 함수 선택에서 previewResponses 를 골라 실행하면, 제출 없이 로그로 응답을 미리 봅니다.
 *   5. 문제가 없으면 submitSyntheticResponses 를 실행합니다. (처음 실행 때 권한 허용 필요)
 *
 * 주의
 *   - 이 응답은 시스템·분석 테스트용 가상 데이터입니다. 실제 사용자 조사 결과로 쓰거나 발표하지 마세요.
 *   - 모든 응답의 I3(마지막 주관식)에 CONFIG.TAG 표시가 붙습니다. 실제 수집 전에는
 *     구글폼 [응답] 탭 > ⋮ > 모든 응답 삭제 로 지워 주세요. 가능하면 폼 사본에서 실행하세요.
 *
 * 문항은 제목 앞의 번호(예: "A1.")나 제목 속 핵심 단어로 찾습니다. 찾지 못한 객관식 문항은
 * 보기 중 하나를 임의로 고르고, 로그에 문항 제목을 남깁니다.
 */

const CONFIG = {
  FORM_ID: '10JdJv1z0jrNB8hS9eCWP-UIeSlW4yge1rjEIN6pTufc', // 대상 구글폼 ID (폼에 연결된 스크립트면 비워도 됨)
  SEED: 20261215,     // 같은 값이면 같은 50명이 만들어집니다
  TAG: '[가상응답]',  // I3 주관식 앞에 붙는 표시
  SLEEP_MS: 300,      // 제출 사이 간격
};

// 여행자 유형별 인원 (합계 50)
const TYPES = [
  { key: 'couple',  label: '20대 커플',       n: 10 },
  { key: 'family',  label: '가족 여행',        n: 9 },
  { key: 'solo',    label: '혼자 여행',        n: 9 },
  { key: 'foreign', label: '외국인 여행자',    n: 7 },
  { key: 'friends', label: '친구 여행',        n: 5 },
  { key: 'crew',    label: '러닝 크루 여행',   n: 5 },
  { key: 'local',   label: '제주 거주 러너',   n: 5 },
];

// 문항 번호 → 제목에서 찾을 핵심 단어 (번호가 제목에 없을 때 사용)
const TITLE_HINTS = {
  CONSENT: '참여 동의',
  A1: '연령대', A2: '제주와의 관계', A3: '며칠', A4: '누구와',
  B1: '얼마나 자주', B2: '몇 km', B3: '페이스', B4: '언제 달리', B5: '쓰는 앱',
  C1: '달려 본 적', C2: '곳은 어디', C3: '정하는 데', C4: '가장 불편', C5: '러닝 코스로 달려 볼',
  D1: '얼마나 중요', D2: '바다길과 숲길', D3: '섬 코스',
  E1: '써 보고 싶나요', E2: '그 이유', E3: '어떤 방식', E4: '기다릴', E5: '조건이 빠졌을', E6: '어떤 문장',
  F1: '꼭 보고 싶은', F2: '몇 개가', F3: '조건을 바꿀', F4: '하고 싶은 일',
  G1: '걱정되는', G2: '특보', G3: '출발 제한',
  H1: '불편했던', H2: '챙겨 가나요', H3: '러닝 스테이션을 이용', H4: '가장 필요한 서비스',
  H5: '기어 드롭을 이용', H6: '빌리고 싶은 품목', H7: '받을 장소', H8: '미리 골라', H9: '가격',
  I1: '횟수', I2: '꼭 있었으면', I3: '좋았던', I4: '인터뷰',
};

// ───────────────────────── 폼 문항 만들기 ─────────────────────────

/**
 * 빈 폼에 docs/사용자 설문지.md의 문항을 만듭니다.
 * 이미 문항이 2개 이상 있는 폼에서는 아무것도 하지 않습니다(덮어쓰기 방지).
 */
function buildSurveyForm() {
  const form = getForm_();
  const existing = form.getItems();
  if (existing.length > 1) {
    Logger.log('문항이 이미 ' + existing.length + '개 있어서 만들지 않았어요.');
    return;
  }
  existing.forEach(it => form.deleteItem(it));   // 빈 "제목 없는 질문" 하나 정리

  form.setTitle('제주 러닝 코스 추천 서비스 사용자 설문')
    .setDescription('제주 콘텐츠 AI 부트캠프에서 제주 러닝 코스를 추천하는 AI 서비스를 만들고 있습니다. ' +
      '제주에서 달릴 때 어떤 점이 불편한지, 어떤 정보가 필요한지 알고 싶어 설문을 준비했습니다. (약 7분)\n\n' +
      '· 응답은 서비스 기획과 발표 자료에만 쓰이며, 통계 형태로만 활용합니다.\n' +
      '· 이름·연락처는 묻지 않습니다. (마지막 인터뷰 참여 문항은 선택이며, 응답 시 프로젝트 종료 후 삭제합니다.)');

  const mc = (title, choices) => form.addMultipleChoiceItem().setTitle(title).setChoiceValues(choices);
  const cb = (title, choices, max) => {
    const it = form.addCheckboxItem().setTitle(title).setChoiceValues(choices);
    if (max) it.setValidation(FormApp.createCheckboxValidation().requireSelectAtMost(max).build());
    return it;
  };
  const page = (title, help) => {
    const pb = form.addPageBreakItem().setTitle(title);
    if (help) pb.setHelpText(help);
    return pb;
  };

  form.addCheckboxItem().setTitle('설문 참여 동의').setRequired(true)
    .setChoiceValues(['위 내용을 확인했고, 설문에 참여하겠습니다.']);

  // A
  const pA = page('A. 기본 정보');
  mc('A1. 연령대를 골라 주세요.', ['10대', '20대', '30대', '40대', '50대 이상']);
  const a2 = mc('A2. 제주와의 관계를 골라 주세요.', ['-']);
  const pA2 = page('A. 기본 정보 (여행자)');
  mc('A3. 제주 여행은 보통 며칠 일정인가요?', ['당일~1박 2일', '2박 3일', '3박 4일~4박 5일', '5박 이상 / 한 달 살기']);
  cb('A4. 주로 누구와 여행하나요? (복수 선택)', ['혼자', '연인·친구', '가족 (아이 동반 포함)', '러닝 크루·동호회']);

  // B
  const pB = page('B. 러닝 습관');
  mc('B1. 평소 얼마나 자주 달리나요?', ['주 3회 이상', '주 1~2회', '한 달에 몇 번', '거의 안 달리지만 여행 가서는 달려 보고 싶어요', '달리지 않아요 (걷기·트레킹만 해요)']);
  mc('B2. 한 번에 보통 몇 km를 달리나요?', ['3km 이하', '3~5km', '5~10km', '10~21km', '21km 이상']);
  mc('B3. 평소 페이스(1km당 시간)를 알고 있나요?', ['5분 미만', '5~6분', '6~7분', '7분 이상', '잘 모르겠어요']);
  cb('B4. 주로 언제 달리나요? (복수 선택)', ['이른 아침 (일출 전후)', '오전', '낮', '해 질 녘', '밤']);
  cb('B5. 러닝 기록이나 코스를 찾을 때 쓰는 앱·서비스가 있나요? (복수 선택)', ['러닝 기록 앱 (Strava, Nike Run Club, Garmin 등)', '지도 앱 (카카오맵, 네이버지도 등)', '블로그·카페·유튜브 검색', 'SNS (인스타그램 등)', '따로 쓰지 않아요']).showOtherOption(true);

  // C
  const pC = page('C. 제주에서 달린 경험과 불편한 점');
  const c1 = mc('C1. 제주에서 달려 본 적이 있나요?', ['-']);
  const pC2 = page('C. 제주에서 달린 경험과 불편한 점 (계속)');
  cb('C2. 제주에서 달린(달리려는) 곳은 어디인가요? (복수 선택)', ['숙소 근처 아무 길', '해안도로', '올레길', '한라산둘레길·숲길·곶자왈', '오름', '공원·운동장 트랙', '마라톤 대회 코스']);
  mc('C3. 제주에서 달릴 코스를 정하는 데 보통 얼마나 걸리나요?', ['5분 이내', '5~15분', '15~30분', '30분 이상', '찾다가 포기한 적이 있어요']);
  cb('C4. 제주에서 코스를 고를 때 무엇이 가장 불편했나요? (최대 3개)', ['코스 정보가 블로그·앱·관광 사이트에 흩어져 있음', '거리와 경로는 알아도 어떤 풍경인지 알기 어려움', '오늘 바람·비 같은 날씨가 달리기에 괜찮은지 모름', '경사·노면(돌길, 흙길) 정보가 부족함', '화장실·편의시설 위치를 모름', '차가 다니는 구간인지 모름', '출발점과 도착점이 달라 돌아오는 방법이 고민됨', '숙소에서 가까운 코스를 찾기 어려움', '특별히 불편한 점이 없었음'], 3).showOtherOption(true);
  mc('C5. 올레길·한라산둘레길을 러닝 코스로 달려 볼 생각이 있나요?', ['꼭 달려 보고 싶어요', '코스가 짧게(5~10km) 잘려 있다면 달려 보고 싶어요', '잘 모르겠어요', '걷기 길이라 달리기에는 맞지 않다고 생각해요']);

  // D
  page('D. 코스를 고르는 기준');
  form.addGridItem().setTitle('D1. 제주에서 코스를 고를 때 다음 항목이 얼마나 중요한가요?')
    .setHelpText('1 = 전혀 중요하지 않음, 5 = 매우 중요')
    .setRows(['거리', '숙소·현재 위치에서 가까움', '풍경 (바다, 숲, 마을)', '오늘 날씨 (바람, 비, 기온)', '오르막 정도·난이도', '일출·일몰 시간대', '계절 풍경 (유채꽃, 억새, 동백 등)', '노면 (포장도로, 흙길, 돌길)', '차량 통행 여부', '화장실·편의시설'])
    .setColumns(['1', '2', '3', '4', '5']);
  mc('D2. 바다길과 숲길 중 어느 쪽을 더 달리고 싶나요?', ['바다길', '숲길', '날씨에 따라 달라요 (예: 바람이 세면 숲길)', '상관없어요']);
  mc('D3. 우도·가파도·추자도 같은 섬 코스도 추천받고 싶나요?', ['네, 함께 보여 주면 좋겠어요', '제가 원할 때만 보여 주면 좋겠어요', '필요 없어요']);

  // E
  page('E. AI 채팅 추천에 대한 생각', '서비스 소개: 채팅창에 "내일 아침 애월 근처 바다 보며 7km"처럼 한 문장을 입력하면, AI가 날씨와 코스 데이터를 조회해 맞는 코스 1~3개를 지도와 함께 보여 줍니다. 추천 범위는 공공데이터에 등록된 올레길·한라산둘레길 38개 코스이며, 원하는 거리만큼 구간을 잘라 추천합니다.');
  mc('E1. 이런 서비스를 써 보고 싶나요?', ['꼭 써 보고 싶어요', '써 볼 것 같아요', '잘 모르겠어요', '쓰지 않을 것 같아요']);
  cb('E2. (E1에서 "잘 모르겠어요"·"쓰지 않을 것 같아요"를 고른 분) 그 이유는 무엇인가요? (복수 선택)', ['AI 추천을 믿기 어려워요', '채팅보다 필터·버튼으로 고르는 게 편해요', '이미 쓰는 앱으로 충분해요', '제주에서 달릴 일이 별로 없어요']).showOtherOption(true);
  mc('E3. 코스를 찾을 때 어떤 방식이 더 편한가요?', ['채팅으로 한 문장 입력', '거리·지역·풍경 필터를 눌러서 고르기', '둘 다 있으면 좋겠어요']);
  mc('E4. 추천 결과를 받을 때까지 얼마나 기다릴 수 있나요?', ['10초 이내', '30초 이내', '1분 이내', '1분 이상도 괜찮아요']);
  mc('E5. 조건이 빠졌을 때 AI가 어떻게 하면 좋겠나요?', ['지역·거리처럼 중요한 조건만 한 번 되물어 주면 좋겠어요', '묻지 말고 알아서 가정한 뒤 가정을 알려 주면 좋겠어요', '빠진 조건은 모두 물어봐 주면 좋겠어요']);
  form.addParagraphTextItem().setTitle('E6. 채팅으로 코스를 찾는다면 어떤 문장을 입력할 것 같나요? 자유롭게 적어 주세요.');

  // F
  page('F. 추천 결과 화면');
  cb('F1. 추천 코스 카드에서 꼭 보고 싶은 정보를 골라 주세요. (복수 선택)', ['코스 이름·구간', '거리·형태 (편도/왕복)', '예상 러닝 시간', '난이도 (오르막 정도)', 'AI가 쓴 추천 이유', '주의할 점 (차량 통행 구간, 출발 제한 시각)', '오늘 날씨 (하늘, 기온, 바람)', '일출·일몰 시각', '화장실·편의시설 위치', '코스 주변 명소 사진']).showOtherOption(true);
  mc('F2. 추천 코스는 몇 개가 적당한가요?', ['1개 (가장 잘 맞는 코스만)', '2~3개', '4~5개', '더 많이']);
  mc('F3. 결과를 본 뒤 "조금 더 짧게", "바다 쪽으로"처럼 채팅으로 조건을 바꿀 수 있다면 쓸 것 같나요?', ['자주 쓸 것 같아요', '가끔 쓸 것 같아요', '쓰지 않을 것 같아요']);
  cb('F4. 추천받은 코스로 하고 싶은 일을 골라 주세요. (복수 선택)', ['즐겨찾기로 저장', '링크로 친구·가족에게 공유', '러닝 앱이나 워치로 경로 보내기', '바로 길 안내 받기']);

  // G
  page('G. 안전 정보');
  cb('G1. 낯선 코스를 달릴 때 가장 걱정되는 점은 무엇인가요? (최대 2개)', ['차량이 다니는 도로 옆 구간', '해가 져서 어두워지는 것', '인적이 드문 숲길', '미끄러운 바윗길·돌길', '강풍·비 같은 날씨', '길을 잃는 것', '특별히 걱정되지 않아요'], 2);
  mc('G2. 강풍·호우 특보가 있는 날, 서비스가 코스 추천 대신 "오늘은 쉬어 가세요"라고 안내한다면 어떻게 느낄 것 같나요?', ['좋아요, 안전이 우선이에요', '안내는 좋지만 코스도 함께 보여 줬으면 해요', '제가 판단할 테니 그냥 추천해 줬으면 해요']);
  mc('G3. 해 질 녘에 달릴 때 "16:20 전에 출발하세요"처럼 출발 제한 시각을 알려 주면 도움이 되나요?', ['매우 도움이 돼요', '조금 도움이 돼요', '필요 없어요']);

  // H
  const pH = page('H. 장비와 RPM 서비스 (러닝 스테이션·기어 드롭)');
  cb('H1. 여행 중 러닝을 할 때 다음 중 불편했던(불편할 것 같은) 점을 골라 주세요. (복수 선택)', ['러닝화·러닝복을 여행 가방에 챙기기 번거로움', '날씨에 맞는 옷(겉옷, 방수 옷)을 준비하지 못함', '달린 뒤 씻을 곳이 없음', '달리는 동안 짐을 맡길 곳이 없음', '출발점과 도착점이 달라 짐을 들고 달리거나 되돌아가야 함', '달린 뒤 회복(스트레칭, 마사지 기기 등)할 곳이 없음', '특별히 불편하지 않음']);
  mc('H2. 제주 여행에 러닝 장비를 챙겨 가나요?', ['신발·옷 모두 챙겨 가요', '신발만 챙겨 가요', '챙기지 않아요 (운동화로 달리거나 안 달려요)', '빌릴 수 있다면 챙기지 않을 것 같아요']);
  form.addSectionHeaderItem().setTitle('러닝 스테이션 소개')
    .setHelpText('한림 해안로에 문을 열 예정인 러닝 거점으로, 러닝 장비 렌탈, 옷 갈아입기·짐 보관, 씻고 회복하는 시설을 제공합니다. 스테이션에서 출발해 돌아오는 5km·10km 코스를 함께 추천합니다.');
  mc('H3. 러닝 스테이션을 이용할 의향이 있나요?', ['꼭 이용하고 싶어요', '코스가 마음에 들면 이용할 것 같아요', '숙소에서 가까우면 이용할 것 같아요', '이용하지 않을 것 같아요']);
  cb('H4. 러닝 스테이션에서 가장 필요한 서비스는 무엇인가요? (최대 2개)', ['샤워', '짐 보관', '옷 갈아입기', '러닝 장비 렌탈', '리커버리 (마사지 기기, 스트레칭 공간)', '다른 러너와 함께 달리기 (그룹 런)'], 2);
  form.addSectionHeaderItem().setTitle('기어 드롭 소개')
    .setHelpText('러닝 장비(신발·의류), 리커버리 디바이스, 보조 물품을 내가 정한 장소와 시간에 받고, 달린 뒤 도착점에서 돌려주는 서비스입니다. 코스를 고르면 AI가 날씨와 코스에 맞는 장비를 미리 골라 두고, 받을 곳·돌려줄 곳을 코스 출발점·도착점으로 채워 줍니다.');
  mc('H5. 기어 드롭을 이용할 의향이 있나요?', ['꼭 이용하고 싶어요', '가격이 적당하면 이용할 것 같아요', '잘 모르겠어요', '이용하지 않을 것 같아요']);
  cb('H6. 기어 드롭으로 빌리고 싶은 품목을 골라 주세요. (복수 선택)', ['러닝화', '러닝 상의·하의', '겉옷 (바람막이, 방수 재킷)', '리커버리 디바이스 (마사지건 등)', '보조 물품 (러닝 벨트, 물병, 수건 등)', '빌리고 싶은 품목이 없어요']);
  mc('H7. 장비를 받을 장소로 어디가 가장 편한가요?', ['숙소', '코스 출발점', '러닝 스테이션', '공항·항구']);
  mc('H8. AI가 날씨와 코스에 맞춰 장비를 미리 골라 주는 기능이 도움이 될까요? (예: "오늘 바람 9m/s · 해안 구간 → 겉옷 추천")', ['매우 도움이 돼요', '조금 도움이 돼요', '직접 고르는 게 좋아요']);
  mc('H9. 기어 드롭(장비 한 세트 전달·회수) 한 번에 적당하다고 생각하는 가격은?', ['1만 원 미만', '1만~2만 원', '2만~3만 원', '3만 원 이상도 괜찮아요', '잘 모르겠어요']);

  // I
  page('I. 마무리');
  mc('I1. 이 서비스가 있다면 제주에서 달리는 횟수가 늘어날 것 같나요?', ['많이 늘어날 것 같아요', '조금 늘어날 것 같아요', '비슷할 것 같아요']);
  form.addParagraphTextItem().setTitle('I2. 서비스에 꼭 있었으면 하는 기능이나 정보가 있다면 적어 주세요.');
  form.addParagraphTextItem().setTitle('I3. 제주에서 달리며 좋았던 코스나 아쉬웠던 경험이 있다면 들려주세요.');
  form.addTextItem().setTitle('I4. (선택) 서비스 시연 테스트나 짧은 인터뷰(15분)에 참여할 의향이 있다면 연락받을 방법을 남겨 주세요. 프로젝트 종료 후 삭제합니다.');

  // 분기: 선택에 따라 다음 섹션으로 이동
  a2.setChoices([
    a2.createChoice('제주에 살고 있어요', pB),
    a2.createChoice('최근 1년 안에 제주 여행을 다녀왔어요', pA2),
    a2.createChoice('앞으로 1년 안에 제주 여행을 갈 계획이에요', pA2),
    a2.createChoice('제주와 관련이 없어요', FormApp.PageNavigationType.SUBMIT),
  ]);
  c1.setChoices([
    c1.createChoice('여러 번 있어요', pC2),
    c1.createChoice('한두 번 있어요', pC2),
    c1.createChoice('없지만 달려 보고 싶어요', pC2),
    c1.createChoice('없고 관심도 없어요', pH),
  ]);
  Logger.log('문항 ' + form.getItems().length + '개를 만들었어요.');
}

// ───────────────────────── 실행 함수 ─────────────────────────

function previewResponses() {
  const people = buildPeople_();
  people.forEach((p, i) => Logger.log('#' + (i + 1) + ' ' + p.label + ' ' + p.age + '\n' + JSON.stringify(p.answers)));
  Logger.log(countByType_(people));
}

// start번째 사람부터 제출하고, deadline(ms)이 지나면 멈춥니다. 다음에 제출할 번호를 돌려줍니다.
function submitSyntheticResponses(start, deadline) {
  start = typeof start === 'number' ? start : 0;
  deadline = typeof deadline === 'number' ? deadline : Date.now() + 5 * 60 * 1000;
  const form = getForm_();
  const items = form.getItems();
  const itemCodes = items.map(codeOf_);
  const unmatched = items.filter((it, i) => !itemCodes[i] && isAnswerable_(it)).map(it => it.getTitle());
  if (unmatched.length) Logger.log('번호를 찾지 못한 문항(임의 응답): ' + unmatched.join(' | '));

  const people = buildPeople_();
  const rand = rng_(CONFIG.SEED + 1);
  let ok = 0, next = start;
  people.forEach((p, idx) => {
    if (idx < next || Date.now() > deadline) return;
    next = idx + 1;
    const resp = form.createResponse();
    items.forEach((item, i) => {
      const code = itemCodes[i];
      if (code && !(code in p.answers)) return;          // 건너뛴 문항
      const ir = toItemResponse_(item, code ? p.answers[code] : null, rand);
      if (ir) resp.withItemResponse(ir);
    });
    try {
      resp.submit();
      ok++;
    } catch (e) {
      Logger.log('#' + (idx + 1) + ' 제출 실패: ' + e.message);
    }
    Utilities.sleep(CONFIG.SLEEP_MS);
  });
  Logger.log('이번 실행 제출 ' + ok + '개, 진행 ' + next + ' / ' + people.length);
  Logger.log(countByType_(people));
  return next;
}

// ───────────────────────── 응답자 만들기 ─────────────────────────

function buildPeople_() {
  const r = rng_(CONFIG.SEED);
  const people = [];
  TYPES.forEach(t => {
    for (let i = 0; i < t.n; i++) people.push(makePerson_(t, r));
  });
  // 유형이 한쪽에 몰리지 않게 섞기
  for (let i = people.length - 1; i > 0; i--) {
    const j = Math.floor(r() * (i + 1));
    [people[i], people[j]] = [people[j], people[i]];
  }
  return people;
}

function makePerson_(t, r) {
  const k = t.key;
  const age = {
    couple: '20대',
    family: pickW_(r, { '30대': 3, '40대': 5, '50대 이상': 1 }),
    solo: pickW_(r, { '20대': 3, '30대': 4, '40대': 2 }),
    foreign: pickW_(r, { '20대': 3, '30대': 3, '40대': 1 }),
    friends: pickW_(r, { '20대': 3, '30대': 2 }),
    crew: pickW_(r, { '30대': 2, '40대': 3, '50대 이상': 2 }),
    local: pickW_(r, { '20대': 1, '30대': 2, '40대': 2, '50대 이상': 1 }),
  }[k];
  // 러닝 빈도: 0 주3회+ / 1 주1~2회 / 2 월 몇 번 / 3 여행 때만 / 4 안 달림
  const freq = +{
    couple: pickW_(r, { 1: 3, 2: 3, 3: 3, 4: 1 }),
    family: pickW_(r, { 0: 1, 1: 3, 2: 2, 3: 2, 4: 1 }),
    solo: pickW_(r, { 0: 3, 1: 4, 2: 2 }),
    foreign: pickW_(r, { 0: 3, 1: 3, 2: 2, 3: 1 }),
    friends: pickW_(r, { 1: 2, 2: 3, 3: 3, 4: 1 }),
    crew: pickW_(r, { 0: 4, 1: 1 }),
    local: pickW_(r, { 0: 3, 1: 2 }),
  }[k];
  const p = { type: k, label: t.label, age, freq, en: k === 'foreign' };
  p.answers = buildAnswers_(p, r);
  return p;
}

function buildAnswers_(p, r) {
  const k = p.type, f = p.freq, a = {};
  const by = (map) => map[k] !== undefined ? map[k] : map._;

  a.CONSENT = ['참여하겠습니다'];
  a.A1 = [p.age];
  if (k === 'local') {
    a.A2 = ['살고 있어요'];
  } else {
    a.A2 = [r() < 0.7 ? '다녀왔어요' : '계획이에요'];
    a.A3 = [by({
      couple: pickW_(r, { '1박 2일': 2, '2박 3일': 5, '3박 4일': 3 }),
      family: pickW_(r, { '2박 3일': 3, '3박 4일': 5, '5박 이상': 2 }),
      solo: pickW_(r, { '1박 2일': 3, '2박 3일': 3, '3박 4일': 2, '5박 이상': 2 }),
      foreign: pickW_(r, { '2박 3일': 2, '3박 4일': 5, '5박 이상': 3 }),
      friends: pickW_(r, { '1박 2일': 3, '2박 3일': 5 }),
      crew: pickW_(r, { '1박 2일': 4, '2박 3일': 3 }),
    })];
    a.A4 = by({
      couple: ['연인·친구'], family: ['가족'], solo: ['혼자'], friends: ['연인·친구'],
      foreign: [r() < 0.5 ? '혼자' : '연인·친구'],
      crew: r() < 0.7 ? ['러닝 크루'] : ['러닝 크루', '연인·친구'],
    });
  }

  a.B1 = [['주 3회 이상', '주 1~2회', '한 달에 몇 번', '여행 가서는', '달리지 않아요'][f]];
  a.B2 = [[
    pickW_(r, { '5~10km': 4, '10~21km': 4, '21km 이상': 1 }),
    pickW_(r, { '3~5km': 4, '5~10km': 5, '10~21km': 1 }),
    pickW_(r, { '3km 이하': 2, '3~5km': 5 }),
    pickW_(r, { '3km 이하': 4, '3~5km': 2 }),
    '3km 이하',
  ][f]];
  a.B3 = [k === 'crew' ? pickW_(r, { '5분 미만': 3, '5~6분': 2 })
    : f === 0 ? pickW_(r, { '5분 미만': 1, '5~6분': 4, '6~7분': 3 })
    : f === 1 ? pickW_(r, { '5~6분': 1, '6~7분': 4, '7분 이상': 2, '잘 모르겠어요': 2 })
    : pickW_(r, { '7분 이상': 2, '잘 모르겠어요': 5 })];
  a.B4 = sample_(r, by({
    couple: ['이른 아침', '해 질 녘', '오전'], family: ['이른 아침', '밤'], solo: ['이른 아침', '오전', '해 질 녘'],
    foreign: ['이른 아침', '오전', '해 질 녘'], friends: ['오전', '해 질 녘', '낮'],
    crew: ['이른 아침', '밤'], local: ['밤', '해 질 녘', '이른 아침'],
  }), 1 + (r() < 0.5 ? 1 : 0));
  a.B5 = f >= 3 && r() < 0.5 ? ['따로 쓰지'] : sample_(r, by({
    couple: ['SNS', '블로그', '러닝 기록 앱'], family: ['지도 앱', '블로그'], solo: ['러닝 기록 앱', '지도 앱', '블로그'],
    foreign: ['러닝 기록 앱', '지도 앱'], friends: ['SNS', '블로그'], crew: ['러닝 기록 앱'], local: ['러닝 기록 앱', 'SNS'],
  }), 1 + (r() < 0.4 ? 1 : 0));

  // C1 — 관심 없으면 C2~G 건너뜀
  a.C1 = [k === 'local' ? '여러 번'
    : k === 'crew' ? pickW_(r, { '여러 번': 2, '한두 번': 3 })
    : f === 4 ? pickW_(r, { '없지만': 1, '관심도 없어요': 1 })
    : f === 3 ? pickW_(r, { '없지만': 4, '한두 번': 1 })
    : pickW_(r, { '여러 번': 1, '한두 번': 3, '없지만': 3 })];
  const engaged = a.C1[0] !== '관심도 없어요';

  if (engaged) {
    a.C2 = sample_(r, by({
      couple: ['해안도로', '올레길', '숙소 근처'], family: ['숙소 근처', '공원'], solo: ['올레길', '해안도로', '한라산둘레길'],
      foreign: ['해안도로', '숙소 근처', '올레길'], friends: ['숙소 근처', '해안도로'],
      crew: ['마라톤 대회', '해안도로', '한라산둘레길', '오름'], local: ['해안도로', '공원', '오름', '한라산둘레길'],
    }), 1 + Math.floor(r() * 3));
    a.C3 = [k === 'local' || k === 'crew' ? pickW_(r, { '5분 이내': 3, '5~15분': 3, '15~30분': 1 })
      : pickW_(r, { '5~15분': 2, '15~30분': 4, '30분 이상': 3, '포기한 적': 2 })];
    if (k === 'local' && r() < 0.3) {
      a.C4 = ['불편한 점이 없었음'];
    } else {
      const pref = by({
        couple: ['풍경인지', '흩어져', '숙소에서 가까운'], family: ['화장실', '차가 다니는', '숙소에서 가까운'],
        solo: ['출발점과 도착점', '날씨가', '흩어져'], foreign: ['흩어져', '화장실', '출발점과 도착점'],
        friends: ['흩어져', '풍경인지', '숙소에서 가까운'], crew: ['경사', '출발점과 도착점', '날씨가'],
        local: ['풍경인지', '경사', '흩어져'],
      });
      const all = ['흩어져', '풍경인지', '날씨가', '경사', '화장실', '차가 다니는', '출발점과 도착점', '숙소에서 가까운'];
      a.C4 = uniq_(sample_(r, pref, 2).concat(sample_(r, all, 1))).slice(0, 1 + Math.floor(r() * 3));
    }
    a.C5 = [k === 'crew' || k === 'local' ? pickW_(r, { '꼭 달려': 4, '짧게': 1 })
      : k === 'family' ? pickW_(r, { '짧게': 4, '잘 모르겠어요': 2, '걷기 길이라': 1 })
      : pickW_(r, { '꼭 달려': 3, '짧게': 4, '잘 모르겠어요': 2, '걷기 길이라': 1 })];

    a.D1 = d1Scores_(p, r);
    a.D2 = [by({
      couple: pickW_(r, { '바다길': 5, '날씨에 따라': 2 }), foreign: pickW_(r, { '바다길': 4, '상관없어요': 1 }),
      crew: pickW_(r, { '숲길': 2, '날씨에 따라': 3 }), local: pickW_(r, { '숲길': 3, '날씨에 따라': 2 }),
      family: pickW_(r, { '날씨에 따라': 3, '상관없어요': 2, '바다길': 1 }),
      _: pickW_(r, { '바다길': 2, '숲길': 1, '날씨에 따라': 2, '상관없어요': 1 }),
    })];
    a.D3 = [k === 'couple' || k === 'foreign' ? pickW_(r, { '함께 보여': 3, '원할 때만': 2 })
      : pickW_(r, { '함께 보여': 1, '원할 때만': 4, '필요 없어요': 1 })];

    const e1w = by({
      crew: { '꼭 써 보고': 1, '써 볼 것 같아요': 2, '잘 모르겠어요': 2 },
      local: { '꼭 써 보고': 1, '써 볼 것 같아요': 2, '잘 모르겠어요': 1, '쓰지 않을': 1 },
      family: { '꼭 써 보고': 2, '써 볼 것 같아요': 4, '잘 모르겠어요': 2 },
      _: { '꼭 써 보고': 4, '써 볼 것 같아요': 4, '잘 모르겠어요': 1 },
    });
    a.E1 = [pickW_(r, e1w)];
    if (a.E1[0] === '잘 모르겠어요' || a.E1[0] === '쓰지 않을') {
      a.E2 = k === 'crew' || k === 'local' ? ['이미 쓰는 앱'] : sample_(r, ['믿기 어려워요', '필터·버튼', '달릴 일이 별로'], 1);
    }
    a.E3 = [pickW_(r, { '채팅으로': 2, '필터를 눌러': 2, '둘 다': 5 })];
    a.E4 = [pickW_(r, { '10초': 3, '30초': 4, '1분 이내': 2, '1분 이상': 1 })];
    a.E5 = [pickW_(r, { '한 번 되물어': 5, '가정한 뒤': 3, '모두 물어봐': 1 })];
    a.E6 = pick_(r, TEXT.E6[k]);

    const f1Pref = by({
      family: ['화장실', '난이도'], couple: ['사진', '일출·일몰', '추천 이유'], foreign: ['화장실', '사진', '코스 이름'],
      crew: ['난이도', '오늘 날씨'], local: ['난이도', '오늘 날씨', '추천 이유'], _: ['추천 이유', '사진', '오늘 날씨'],
    });
    const f1Rest = ['코스 이름', '거리·형태', '난이도', '추천 이유', '오늘 날씨', '일출·일몰', '화장실', '사진'];
    a.F1 = uniq_(['거리·형태', '예상 러닝 시간', '주의할 점'].filter(() => r() < 0.85)
      .concat(f1Pref).concat(sample_(r, f1Rest, Math.floor(r() * 3))));
    a.F2 = [k === 'crew' ? pickW_(r, { '1개': 2, '2~3개': 3 })
      : k === 'foreign' ? pickW_(r, { '2~3개': 3, '4~5개': 2 })
      : pickW_(r, { '1개': 1, '2~3개': 6, '4~5개': 1 })];
    a.F3 = [pickW_(r, { '자주': 3, '가끔': 4, '쓰지 않을': 1 })];
    a.F4 = uniq_(sample_(r, by({
      crew: ['워치', '즐겨찾기'], local: ['워치', '즐겨찾기', '공유'], couple: ['공유', '즐겨찾기', '길 안내'],
      family: ['길 안내', '공유'], foreign: ['길 안내', '즐겨찾기'], _: ['즐겨찾기', '공유', '길 안내'],
    }), 1 + Math.floor(r() * 2)));

    a.G1 = k === 'local' && r() < 0.3 ? ['걱정되지 않아요'] : sample_(r, by({
      family: ['차량이 다니는', '어두워지는'], couple: ['어두워지는', '미끄러운', '차량이 다니는'],
      solo: ['인적이 드문', '길을 잃는', '어두워지는'], foreign: ['길을 잃는', '차량이 다니는'],
      friends: ['차량이 다니는', '길을 잃는'], crew: ['강풍', '미끄러운'], local: ['차량이 다니는', '강풍'],
    }), 1 + (r() < 0.6 ? 1 : 0));
    a.G2 = [k === 'family' ? '안전이 우선'
      : k === 'crew' ? pickW_(r, { '함께 보여': 3, '그냥 추천': 2 })
      : pickW_(r, { '안전이 우선': 5, '함께 보여': 3, '그냥 추천': 1 })];
    a.G3 = [pickW_(r, { '매우 도움': 5, '조금 도움': 3, '필요 없어요': 1 })];
  }

  a.H1 = k === 'local' && r() < 0.4 ? ['특별히 불편하지'] : uniq_(sample_(r, by({
    couple: ['챙기기 번거로움', '씻을 곳', '짐을 맡길'], family: ['짐을 맡길', '씻을 곳', '챙기기 번거로움'],
    solo: ['출발점과 도착점이 달라', '짐을 맡길', '씻을 곳'], foreign: ['챙기기 번거로움', '날씨에 맞는 옷', '씻을 곳'],
    friends: ['챙기기 번거로움', '씻을 곳'], crew: ['회복', '출발점과 도착점이 달라', '씻을 곳'], local: ['씻을 곳', '회복'],
  }), 1 + Math.floor(r() * 3)));
  a.H2 = [by({
    crew: '모두 챙겨', local: '모두 챙겨',
    couple: pickW_(r, { '신발만': 3, '챙기지 않아요': 2, '빌릴 수 있다면': 3 }),
    family: pickW_(r, { '신발만': 2, '챙기지 않아요': 4, '빌릴 수 있다면': 2 }),
    foreign: pickW_(r, { '신발만': 3, '빌릴 수 있다면': 4 }),
    solo: pickW_(r, { '모두 챙겨': 3, '신발만': 3, '빌릴 수 있다면': 2 }),
    friends: pickW_(r, { '신발만': 2, '챙기지 않아요': 3, '빌릴 수 있다면': 2 }),
  })];
  a.H3 = [by({
    local: pickW_(r, { '코스가 마음에 들면': 3, '이용하지 않을': 2 }),
    crew: pickW_(r, { '꼭 이용': 2, '코스가 마음에 들면': 3 }),
    _: pickW_(r, { '꼭 이용': 2, '코스가 마음에 들면': 3, '숙소에서 가까우면': 4, '이용하지 않을': 1 }),
  })];
  a.H4 = sample_(r, by({
    crew: ['리커버리', '그룹 런', '샤워'], local: ['샤워', '그룹 런', '리커버리'], family: ['짐 보관', '샤워'],
    foreign: ['샤워', '짐 보관', '장비 렌탈'], couple: ['샤워', '옷 갈아입기', '장비 렌탈'],
    _: ['샤워', '짐 보관', '장비 렌탈', '옷 갈아입기'],
  }), 1 + (r() < 0.7 ? 1 : 0));
  a.H5 = [by({
    local: pickW_(r, { '잘 모르겠어요': 2, '이용하지 않을': 3 }),
    crew: pickW_(r, { '가격이 적당하면': 2, '잘 모르겠어요': 2, '이용하지 않을': 2 }),
    foreign: pickW_(r, { '꼭 이용': 3, '가격이 적당하면': 3 }),
    _: pickW_(r, { '꼭 이용': 2, '가격이 적당하면': 5, '잘 모르겠어요': 2, '이용하지 않을': 1 }),
  })];
  a.H6 = a.H5[0] === '이용하지 않을' ? ['품목이 없어요'] : uniq_(sample_(r, by({
    crew: ['리커버리 디바이스', '보조 물품'], local: ['리커버리 디바이스'], family: ['러닝화', '보조 물품'],
    foreign: ['러닝화', '상의·하의', '겉옷'], couple: ['러닝화', '상의·하의', '겉옷'], _: ['러닝화', '겉옷', '보조 물품'],
  }), 1 + Math.floor(r() * 3)));
  a.H7 = [by({
    family: pickW_(r, { '숙소': 5, '코스 출발점': 1 }), foreign: pickW_(r, { '숙소': 3, '공항·항구': 2 }),
    crew: pickW_(r, { '코스 출발점': 3, '러닝 스테이션': 1 }), local: pickW_(r, { '코스 출발점': 2, '러닝 스테이션': 2 }),
    _: pickW_(r, { '숙소': 4, '코스 출발점': 3, '러닝 스테이션': 1, '공항·항구': 1 }),
  })];
  a.H8 = [k === 'crew' || k === 'local' ? pickW_(r, { '조금 도움': 2, '직접 고르는': 3 })
    : pickW_(r, { '매우 도움': 4, '조금 도움': 4, '직접 고르는': 1 })];
  a.H9 = [k === 'foreign' ? pickW_(r, { '1만~2만': 2, '2만~3만': 3, '3만 원 이상': 2 })
    : pickW_(r, { '1만 원 미만': 3, '1만~2만': 5, '2만~3만': 2, '잘 모르겠어요': 2 })];

  a.I1 = [!engaged ? pickW_(r, { '조금 늘어날': 1, '비슷할': 3 })
    : pickW_(r, { '많이 늘어날': 3, '조금 늘어날': 5, '비슷할': 2 })];
  if (r() < 0.55) a.I2 = pick_(r, p.en ? TEXT.I2_EN : TEXT.I2);
  a.I3 = (CONFIG.TAG + ' ' + pick_(r, p.en ? TEXT.I3_EN : (engaged ? TEXT.I3 : TEXT.I3_NONE))).trim();
  // I4(연락처)는 비워 둡니다.
  return a;
}

// D1 행렬형: 항목별 1~5점
function d1Scores_(p, r) {
  const base = {
    dist: 4, near: 4, scenery: 4, weather: 3, hill: 3, sun: 3, season: 3, surface: 2, traffic: 3, toilet: 3,
  };
  const adj = {
    couple: { scenery: 1, sun: 2, season: 1 }, family: { near: 1, traffic: 2, toilet: 2, hill: -1 },
    solo: { weather: 1, dist: 1 }, foreign: { scenery: 1, toilet: 2, near: 1 }, friends: { scenery: 1, near: 1 },
    crew: { dist: 1, hill: 2, surface: 2, near: -2, toilet: -1 }, local: { season: 2, hill: 1, near: -1, surface: 1 },
  }[p.type] || {};
  const out = {};
  Object.keys(base).forEach(key => {
    const noise = r() < 0.25 ? -1 : r() < 0.33 ? 1 : 0;
    out[key] = Math.max(1, Math.min(5, base[key] + (adj[key] || 0) + noise));
  });
  return out;
}

const D1_ROW_KEYS = [
  ['계절', 'season'], ['가까', 'near'], ['풍경', 'scenery'], ['날씨', 'weather'], ['오르막', 'hill'],
  ['일출', 'sun'], ['노면', 'surface'], ['차량', 'traffic'], ['화장실', 'toilet'], ['거리', 'dist'],
];

const TEXT = {
  E6: {
    couple: ['내일 아침 일출 보면서 바다 5km 달리고 싶어요', '협재 근처에서 해 질 녘 노을 보며 6km', '둘이 천천히 달릴 수 있는 평탄한 해안 코스 5km', '함덕 숙소 근처 바다 보면서 가볍게 4km'],
    family: ['아이들 자는 동안 숙소 근처에서 1시간 정도 달릴 코스', '서귀포 숙소 근처 숲길 8km, 오르막 적은 곳', '아침 7시 출발 중문 근처 5km', '가족이랑 걸어도 되는 짧은 바다 코스'],
    solo: ['바람 없는 숲길 10km', '성산 근처 올레길 구간 7km, 신발 빌릴래요', '사람이 좀 다니는 해안 코스 8km', '버스로 갈 수 있는 올레길 10km'],
    foreign: ['Easy 5km coastal run near Jeju city tomorrow morning', 'Sunrise run near Seongsan, about 6km', 'Flat route near my hotel in Aewol, 7km, I need to rent shoes', 'Forest trail around 10km with not too many hills'],
    friends: ['친구들이랑 애월 카페거리 근처 5km', '아침에 가볍게 바다 보며 달리기', '유채꽃 보이는 코스 있으면 추천해 줘', '월정리 근처 4km, 다 같이 뛸 수 있는 곳'],
    crew: ['하프 훈련용으로 오르막 있는 15km 코스', '한라산둘레길 15km 트레일 느낌으로', '일요일 새벽 크루 단체런 10km 해안 코스', '대회 전 컨디션 조절용 평탄한 8km'],
    local: ['맨날 달리던 해안도로 말고 억새 보이는 새 코스 10km', '퇴근하고 제주시 근처 7km', '동백 피는 숲길 코스 있어?', '주말 아침 서귀포 쪽 처음 가 보는 올레길 12km'],
  },
  I2: ['화장실·편의점 위치를 지도에 같이 보여 주면 좋겠어요', '러닝 후 들를 카페·식당 추천', '버스로 출발점까지 가는 방법', '워치로 경로를 바로 내보내는 기능', '바람 방향을 고려한 달리기 방향 안내', '코스 사진이나 영상', '같이 달릴 사람 찾기', '물 마실 수 있는 곳 표시'],
  I2_EN: ['English support for the whole app', 'Public transport info to the start point', 'Water refill spots on the map', 'Rough cost of gear rental shown up front'],
  I3: ['협재 해변 따라 달린 아침이 정말 좋았어요', '해안도로에서 차가 많아 조금 무서웠어요', '올레길 표시를 놓쳐서 길을 잃은 적이 있어요', '바람이 너무 세서 중간에 포기했어요', '사려니숲길이 시원해서 좋았어요', '달리고 나서 씻을 곳이 없어 불편했어요', '아직 제주에서 달려 본 적은 없어요', '성산 일출 보면서 달린 게 기억에 남아요'],
  I3_NONE: ['여행 가서는 주로 걷기만 해요', '달리기는 안 하지만 장비 대여는 관심 있어요', '특별한 경험은 없어요'],
  I3_EN: ['Loved running along the coast near Hamdeok', 'It was hard to find route info in English', 'Strong wind made the coastal run tough', 'I have not run in Jeju yet but would love to'],
};

// ───────────────────────── 폼 응답 변환 ─────────────────────────

function codeOf_(item) {
  const title = item.getTitle() || '';
  const m = title.match(/^\s*([A-I]\d{1,2})\s*[.)]/);
  if (m) return m[1];
  for (const code of Object.keys(TITLE_HINTS)) {
    if (title.indexOf(TITLE_HINTS[code]) >= 0) return code;
  }
  return null;
}

function isAnswerable_(item) {
  const T = FormApp.ItemType;
  return [T.MULTIPLE_CHOICE, T.CHECKBOX, T.LIST, T.GRID, T.SCALE, T.TEXT, T.PARAGRAPH_TEXT].indexOf(item.getType()) >= 0;
}

function toItemResponse_(item, ans, r) {
  const T = FormApp.ItemType;
  switch (item.getType()) {
    case T.MULTIPLE_CHOICE: {
      const it = item.asMultipleChoiceItem();
      return it.createResponse(matchOne_(values_(it), ans, r));
    }
    case T.LIST: {
      const it = item.asListItem();
      return it.createResponse(matchOne_(values_(it), ans, r));
    }
    case T.CHECKBOX: {
      const it = item.asCheckboxItem();
      const vals = values_(it);
      const picked = uniq_((Array.isArray(ans) ? ans : []).map(kw => find_(vals, kw)).filter(Boolean));
      return it.createResponse(picked.length ? picked : [pick_(r, vals)]);
    }
    case T.GRID: {
      const it = item.asGridItem();
      const cols = it.getColumns();
      const row = it.getRows().map(rowTitle => {
        const hit = D1_ROW_KEYS.find(([kw]) => rowTitle.indexOf(kw) >= 0);
        const score = ans && hit ? ans[hit[1]] : 1 + Math.floor(r() * 5);
        return cols[Math.round((score - 1) / 4 * (cols.length - 1))];
      });
      return it.createResponse(row);
    }
    case T.SCALE: {
      const it = item.asScaleItem();
      return it.createResponse(it.getLowerBound() + Math.floor(r() * (it.getUpperBound() - it.getLowerBound() + 1)));
    }
    case T.TEXT:
    case T.PARAGRAPH_TEXT: {
      if (typeof ans !== 'string' || !ans) return null;
      return (item.getType() === T.TEXT ? item.asTextItem() : item.asParagraphTextItem()).createResponse(ans);
    }
    default:
      return null;
  }
}

function values_(it) {
  return it.getChoices().map(c => c.getValue());
}

function matchOne_(vals, ans, r) {
  const kw = Array.isArray(ans) ? ans[0] : ans;
  return (kw && find_(vals, kw)) || pick_(r, vals);
}

// 보기 찾기: 완전히 같은 것 → 앞부분이 같은 것 → 포함하는 것 순서
function find_(vals, kw) {
  const n = s => String(s).replace(/\s+/g, '').replace(/[–—]/g, '~');
  const k = n(kw);
  return vals.find(v => n(v) === k) || vals.find(v => n(v).indexOf(k) === 0) || vals.find(v => n(v).indexOf(k) >= 0) || null;
}

// ───────────────────────── 난수 도우미 ─────────────────────────

function rng_(seed) {
  let s = seed >>> 0;
  return function () {
    s = (s + 0x6D2B79F5) >>> 0;
    let t = s;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}
function pick_(r, arr) { return arr[Math.floor(r() * arr.length)]; }
function pickW_(r, weights) {
  const keys = Object.keys(weights);
  const total = keys.reduce((s, k) => s + weights[k], 0);
  let x = r() * total;
  for (const k of keys) { x -= weights[k]; if (x < 0) return k; }
  return keys[keys.length - 1];
}
function sample_(r, arr, n) {
  const copy = arr.slice();
  for (let i = copy.length - 1; i > 0; i--) {
    const j = Math.floor(r() * (i + 1));
    [copy[i], copy[j]] = [copy[j], copy[i]];
  }
  return copy.slice(0, Math.min(n, copy.length));
}
function uniq_(arr) { return arr.filter((v, i) => arr.indexOf(v) === i); }
function countByType_(people) {
  const c = {};
  people.forEach(p => { c[p.label] = (c[p.label] || 0) + 1; });
  return '유형별 인원: ' + JSON.stringify(c);
}

function getForm_() {
  return CONFIG.FORM_ID ? FormApp.openById(CONFIG.FORM_ID) : FormApp.getActiveForm();
}

/**
 * 폼을 잠시 게시하고 응답 받기를 켠 뒤, 이미 들어간 응답 다음 사람부터 가상 응답을 제출합니다.
 * 실행 시간 제한(6분) 때문에 한 번에 4분 30초까지만 제출하고, 끝나면 응답 받기와 게시를 끕니다.
 * 50개가 다 들어갈 때까지 여러 번 실행하면 됩니다.
 */
function publishSubmitAndClose() {
  const form = getForm_();
  const done = form.getResponses().length;
  if (done >= CONFIG_COUNT_()) {
    Logger.log('이미 ' + done + '개가 제출돼 있어요.');
  } else {
    form.setPublished(true);
    form.setAcceptingResponses(true);
    try {
      submitSyntheticResponses(done, Date.now() + 4.5 * 60 * 1000);
    } finally {
      form.setAcceptingResponses(false);
      form.setPublished(false);
    }
  }
  Logger.log('응답 받기·게시를 껐어요. 응답 수: ' + form.getResponses().length + ' / ' + CONFIG_COUNT_());
}

function CONFIG_COUNT_() {
  return TYPES.reduce((s, t) => s + t.n, 0);
}

/**
 * 폼에 들어온 응답을 문항별로 집계해 로그에 남깁니다.
 * 객관식·체크박스는 보기별 개수, 행렬형은 행별 평균, 주관식은 응답 수와 예시 3개.
 */
function summarizeResponses() {
  const form = getForm_();
  const responses = form.getResponses();
  const T = FormApp.ItemType;
  Logger.log('총 응답 수: ' + responses.length);
  form.getItems().forEach(item => {
    const type = item.getType();
    if ([T.MULTIPLE_CHOICE, T.CHECKBOX, T.LIST, T.GRID, T.TEXT, T.PARAGRAPH_TEXT].indexOf(type) < 0) return;
    const answers = responses.map(r => r.getResponseForItem(item)).filter(Boolean).map(ir => ir.getResponse());
    let out;
    if (type === T.GRID) {
      const rows = item.asGridItem().getRows();
      out = rows.map((row, i) => {
        const vals = answers.map(a => Number(a[i])).filter(v => !isNaN(v) && v > 0);
        const avg = vals.reduce((s, v) => s + v, 0) / (vals.length || 1);
        return row + ' ' + avg.toFixed(2);
      }).join(' | ');
    } else if (type === T.TEXT || type === T.PARAGRAPH_TEXT) {
      out = answers.slice(0, 3).join(' / ');
    } else {
      const c = {};
      answers.forEach(a => [].concat(a).forEach(v => { c[v] = (c[v] || 0) + 1; }));
      out = Object.keys(c).sort((a, b) => c[b] - c[a]).map(k => k + '=' + c[k]).join(' | ');
    }
    Logger.log('[' + item.getTitle().slice(0, 40) + '] n=' + answers.length + ' :: ' + out);
  });
}
