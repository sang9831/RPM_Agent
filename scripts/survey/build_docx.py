"""분석 결과·인사이트·대표 그룹·페르소나를 docs/report.docx 로 만든다 (표만 사용, 그래프 없음).
외부 패키지 없이 표준 라이브러리만 쓴다. docs/report.html 의 집계를 node 로 뽑아서 쓴다.
사용: python scripts/survey/build_docx.py
"""
import html, json, os, re, subprocess, tempfile, zipfile
from xml.sax.saxutils import escape

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), '..', '..'))
HTML = os.path.join(ROOT, 'docs', 'report.html')
OUT = os.path.join(ROOT, 'docs', 'report.docx')
tmp = os.path.join(tempfile.gettempdir(), 'report_export.json')
subprocess.run(['node', os.path.join(ROOT, 'scripts', 'survey', 'export_data.js'), HTML, tmp], check=True, stdout=subprocess.DEVNULL)
D = json.load(open(tmp, encoding='utf-8'))
H = D['html']
N = D['n']
synthetic = '[가상응답]' in open(HTML, encoding='utf-8').read()

# ---------- 글 다루기 ----------
def text_of(s):
    s = re.sub(r'<a [^>]*>([^<]*)</a>', r' (\1)', s)
    s = re.sub(r'</(div|li|p|h\d|dd|dt)>', ' ', s)
    s = re.sub(r'<[^>]+>', '', s)
    return re.sub(r'\s+', ' ', html.unescape(s)).replace(' ,', ',').replace(' ·', ' ·').strip()

def clean(l):
    return re.sub(r'\s*[(（][^)）]*[)）]', '', l).strip()

def pc(c, n):
    return f'{round(100 * c / n)}%' if n else '0%'

# ---------- OOXML 조각 ----------
W = 9638  # 본문 너비(dxa), A4 여백 2cm
def run(t, b=False, sz=None, color=None, i=False):
    pr = ''
    if b: pr += '<w:b/>'
    if i: pr += '<w:i/>'
    if color: pr += f'<w:color w:val="{color}"/>'
    if sz: pr += f'<w:sz w:val="{sz}"/><w:szCs w:val="{sz}"/>'
    return f'<w:r>{"<w:rPr>"+pr+"</w:rPr>" if pr else ""}<w:t xml:space="preserve">{escape(t)}</w:t></w:r>'

def para(content, style=None, align=None, before=None, after=None, keep=False, ind=None, shade=None):
    pr = ''
    if style: pr += f'<w:pStyle w:val="{style}"/>'
    if keep: pr += '<w:keepNext/>'
    if shade: pr += f'<w:shd w:val="clear" w:color="auto" w:fill="{shade}"/>'
    if before is not None or after is not None:
        pr += f'<w:spacing{f" w:before=\"{before}\"" if before is not None else ""}{f" w:after=\"{after}\"" if after is not None else ""}/>'
    if ind: pr += f'<w:ind w:left="{ind[0]}" w:hanging="{ind[1]}"/>'
    if align: pr += f'<w:jc w:val="{align}"/>'
    if isinstance(content, str) and not content.startswith('<w:r'):
        content = run(content)
    return f'<w:p>{"<w:pPr>"+pr+"</w:pPr>" if pr else ""}{content}</w:p>'

def h(text, lvl):
    return para(run(text), style=f'Heading{lvl}')

def bullet(text):
    return para(run('• ' + text), ind=(360, 240), after=60)

def cell(content, w, head=False, align=None, fill=None, bold=False):
    shade = fill or ('0F766E' if head else None)
    tc = f'<w:tcW w:w="{w}" w:type="dxa"/>' + (f'<w:shd w:val="clear" w:color="auto" w:fill="{shade}"/>' if shade else '') + '<w:vAlign w:val="center"/>'
    if isinstance(content, str) and not content.startswith('<w:r'):
        content = run(content, b=head or bold, color='FFFFFF' if head else None)
    return f'<w:tc><w:tcPr>{tc}</w:tcPr>{para(content, align=align, before=40, after=40)}</w:tc>'

def table(rows, widths, aligns=None, head=True, label_col=False):
    tw = sum(widths)
    t = ('<w:tbl><w:tblPr><w:tblStyle w:val="TableGrid"/>' f'<w:tblW w:w="{tw}" w:type="dxa"/><w:tblLayout w:type="fixed"/>'
         '<w:tblBorders>' + ''.join(f'<w:{s} w:val="single" w:sz="4" w:space="0" w:color="BFCFCF"/>' for s in ('top', 'left', 'bottom', 'right', 'insideH', 'insideV')) +
         '</w:tblBorders><w:tblCellMar><w:left w:w="100" w:type="dxa"/><w:right w:w="100" w:type="dxa"/></w:tblCellMar></w:tblPr>'
         '<w:tblGrid>' + ''.join(f'<w:gridCol w:w="{w}"/>' for w in widths) + '</w:tblGrid>')
    for ri, r in enumerate(rows):
        is_head = head and ri == 0
        trpr = '<w:trPr><w:cantSplit/>' + ('<w:tblHeader/>' if is_head else '') + '</w:trPr>'
        cs = ''
        for ci, v in enumerate(r):
            al = (aligns[ci] if aligns else None)
            if is_head: al = 'center'
            fill = 'E6F2F1' if (label_col and ci == 0 and not is_head) else None
            cs += cell(v, widths[ci], head=is_head, align=al, fill=fill, bold=(label_col and ci == 0))
        t += f'<w:tr>{trpr}{cs}</w:tr>'
    return t + '</w:tbl>' + para('', after=80)

body = []
add = body.append

# ---------- 표지·머리말 ----------
add(para(run('제주 러닝 코스 추천 서비스 설문 리포트'), style='Title'))
add(para(run(f'응답 {N}건 · 자료: Google Forms 응답 엑셀(docs/설문결과.xlsx)', color='5B6B6B'), after=120))
if synthetic:
    add(table([[run('테스트용 리포트예요. ', b=True, color='9A3412') + run('이 응답은 스크립트로 만든 가상 응답이라 실제 사용자 의견이 아니에요. 화면과 집계가 제대로 동작하는지 확인하는 용도로만 쓰고, 발표 자료에는 실제 응답으로 다시 만든 리포트를 쓰세요.', color='9A3412')]], [W], head=False))
add(para(run('그래프는 report.html 과 report.xlsx 에 있고, 이 문서는 같은 결과를 표 숫자로 정리했어요.', color='5B6B6B', sz=19), after=160))

# 핵심 수치와 요약
add(h('1. 핵심 요약', 1))
kpis = re.findall(r'<div class="v">(.*?)</div><div class="l">(.*?)</div>', H['kpis'])
add(table([['지표', '값']] + [[text_of(l), text_of(v)] for v, l in kpis], [6638, 3000], aligns=[None, 'center']))
for li in re.findall(r'<li>(.*?)</li>', H['highlights'], re.S):
    add(bullet(text_of(li)))

# ---------- 인사이트 ----------
add(h('2. 핵심 인사이트 5가지', 1))
ins = re.findall(r'<div class="ins"><div class="no">(\d+)</div><div><h3>(.*?)</h3>(.*?)</div></div>(?=<div class="ins"|<p class="ins-note")', H['sec-insight'], re.S)
for no, title, rest in ins:
    rws = re.findall(r'<div class="row"><b>(.*?)</b><div>(.*?)</div></div>', rest, re.S)
    add(h(f'인사이트 {no}. {text_of(title)}', 3))
    add(table([[text_of(a), text_of(b)] for a, b in rws], [1500, 8138], head=False, label_col=True))
note = re.search(r'<p class="ins-note">(.*?)</p>', H['sec-insight'], re.S)
if note: add(para(run(text_of(note.group(1)), color='5B6B6B', sz=18)))

# ---------- 대표 그룹 ----------
groups = []
for m in re.finditer(r'<div class="seg"[^>]*><h3>(.*?)</h3>\s*<div class="big">(.*?)<small>(.*?)</small></div>\s*<dl>(.*?)</dl></div>', H['sec-seg'], re.S):
    kv = {text_of(a): text_of(b) for a, b in re.findall(r'<dt>(.*?)</dt><dd>(.*?)</dd>', m.group(4), re.S)}
    groups.append({'name': text_of(m.group(1)), 'share': text_of(m.group(2)), 'n': text_of(m.group(3)), 'kv': kv})
lead = re.search(r'<p class="lead">(.*?)</p>', H['sec-seg'], re.S)
add(h(f'3. 응답자 대표 그룹 {len(groups)}개', 1))
add(para(run(text_of(lead.group(1)))))
add(table([['그룹', '비율(인원)', '연령', '가장 큰 불편', '가장 원하는 기능']] +
          [[g['name'], f"{g['share']} ({g['n']})", g['kv'].get('연령', ''), g['kv'].get('가장 큰 불편', ''), g['kv'].get('가장 원하는 기능', '')] for g in groups],
          [2100, 1100, 1700, 2538, 2200], aligns=[None, 'center', None, None, None]))
for g in groups:
    add(h(f"{g['name']} — {g['share']} ({g['n']})", 3))
    add(table([[k, v] for k, v in g['kv'].items()], [1900, 7738], head=False, label_col=True))

# ---------- 페르소나 ----------
def first(s):  # "40대 50%, 30대 40%" -> "40대"
    return s.split(',')[0].split(' ')[0] if s else ''
PERSONA = [
    dict(name='박준호', tag='제주에 사는 러닝 크루 회원', age_note='40대 중심',
         scene='크루와 주말마다 올레길과 해안도로를 달리는 러너예요. 거리는 익숙하지만 새 코스를 찾을 때마다 지도와 후기를 일일이 확인해요.',
         goal='경사와 노면을 미리 알고, 달린 기록을 앱·워치로 바로 옮기고 싶어요.',
         app=['추천 카드에 경사·노면 정보를 먼저 보여 줘요.', '러닝 앱·워치로 경로를 내보내는 기능을 넣어요.', '장비는 코스 출발점에서 받을 수 있게 해요.']),
    dict(name='이수진', tag='가족과 3박 4일 여행 중인 엄마', age_note='30~50대',
         scene='아이와 남편이 함께하는 가족 여행이에요. 아침에 짧게 달리고 싶지만 아이들을 두고 멀리 가기 어렵고, 낯선 길의 차량이 신경 쓰여요.',
         goal='차가 다니는 구간과 난이도를 먼저 알고, 짐은 맡긴 채 가볍게 달리고 싶어요.',
         app=['카드 위쪽에 차가 다니는 구간·주의할 점·난이도를 고정해서 보여 줘요.', '스테이션에서 짐 보관을 먼저 안내해요.', '장비는 숙소로 받을 수 있게 해요.']),
    dict(name='엠마', tag='혼자 제주에 온 외국인 여행자', age_note='20대 중심',
         scene='혼자 3박으로 제주를 여행하는 러너예요. 한국어 정보가 부족해 길을 잃거나 돌아오는 교통편이 걱정돼 코스를 고르는 데 오래 걸려요.',
         goal='영어로 안내받고, 출발점으로 돌아오는 방법까지 한 번에 알고 싶어요.',
         app=['편도·왕복과 돌아오는 방법을 카드에 적어요.', '출발점까지의 대중교통 정보를 함께 보여 줘요.', '영어 안내와 바로 길 안내를 지원해요.']),
    dict(name='최민지', tag='친구와 제주 여행을 온 20대', age_note='20대 중심',
         scene='여행의 한 부분으로 짧게 달려 보고 싶은 사람이에요. 거리 숫자보다 어떤 풍경인지가 궁금하고, 달린 뒤 씻을 곳이 없을까 봐 망설여요.',
         goal='예쁜 풍경과 일출·일몰 시각을 알고, 달린 뒤 샤워까지 해결하고 싶어요.',
         app=['카드에 명소 사진과 일출·일몰 시각을 보여 줘요.', '샤워가 되는 스테이션을 코스와 함께 추천해요.', '5~10km 짧은 코스를 기본 예시로 둬요.']),
]
add(h('4. 페르소나', 1))
add(para(run('대표 그룹마다 가상 인물 한 명을 만들었어요. 이름과 상황 설명은 예시이고, 표의 숫자는 응답에서 계산한 그룹 값이에요.' + (' 응답이 가상 응답이라 인물도 실제 사용자가 아니에요.' if synthetic else ''))))
for i, g in enumerate(groups[:len(PERSONA)]):
    p = PERSONA[i]
    kv = g['kv']
    add(h(f"페르소나 {i+1}. {p['name']} — {p['tag']}", 3))
    rows = [
        ['소속 그룹', f"{g['name']} ({g['share']}, {g['n']})"],
        ['동행', kv.get('동행', '')],
        ['연령', f"{p['age_note']} · {kv.get('연령', '')}"],
        ['러닝·언어', kv.get('러닝·언어', '')],
        ['이동·장소', kv.get('이동·장소', '')],
        ['상황', p['scene']],
        ['원하는 것', p['goal']],
        ['가장 큰 불편', kv.get('가장 큰 불편', '')],
        ['가장 원하는 기능', kv.get('가장 원하는 기능', '')],
        ['유독 원하는 것', kv.get('유독 원하는 것', '')],
        ['앱에서 해 줄 일', ' / '.join(p['app'])],
    ]
    add(table(rows, [1900, 7738], head=False, label_col=True))

# ---------- 문항별 분석 ----------
add(h('5. 문항별 분석 결과', 1))
sec_prev = None
for q in D['items']:
    if q['sec'] != sec_prev:
        add(h(q['sec'], 2)); sec_prev = q['sec']
    meta = ' · '.join(x for x in [q.get('meta'), f"{q['n']}명 응답"] if x)
    add(para(run(f"{q['id']}. {q['title']}", b=True, sz=22) + run('  ' + meta, color='5B6B6B', sz=18), keep=True, before=200, after=60))
    rows = q['rows']
    if q['kind'] == 'grid':
        t = [['항목', '평균 점수(1~5)', '4점 이상 응답', '4점 이상 비율']] + [[r['label'], f"{r['mean']:.2f}", f"{r['high']}명", pc(r['high'], r['n'])] for r in rows]
        add(table(t, [4038, 1900, 1850, 1850], aligns=[None, 'center', 'center', 'center']))
    elif q['kind'] == 'text':
        tone = {'pos': '긍정', 'neg': '아쉬움', 'neu': '중립'}
        t = [['주제', '건수', '비율', '대표 답변']] + [[r['label'] + f" ({tone.get(r['tone'], '')})", f"{r['count']}건", pc(r['count'], q['n']), ' / '.join('“' + x + '”' for x in r['quotes'][:2])] for r in rows]
        add(table(t, [2900, 800, 800, 5138], aligns=[None, 'center', 'center', None]))
    else:
        t = [['항목', '응답 수', '비율']] + [[clean(r['label']), f"{r['count']}명", pc(r['count'], q['n'])] for r in rows]
        add(table(t, [6338, 1650, 1650], aligns=[None, 'center', 'center']))
        if q.get('multi'):
            add(para(run('복수 선택이라 비율의 합이 100%를 넘을 수 있어요.', color='5B6B6B', sz=18), after=60))
    for ln in q.get('lines', []):
        add(bullet(ln))

# ---------- 파일 묶기 ----------
sect = ('<w:sectPr><w:footerReference w:type="default" r:id="rId2"/><w:pgSz w:w="11906" w:h="16838"/>'
        '<w:pgMar w:top="1134" w:right="1134" w:bottom="1134" w:left="1134" w:header="567" w:footer="567" w:gutter="0"/></w:sectPr>')
NS = 'xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"'
document = f'<?xml version="1.0" encoding="UTF-8" standalone="yes"?><w:document {NS}><w:body>{"".join(body)}{sect}</w:body></w:document>'
FONT = '<w:rFonts w:ascii="Malgun Gothic" w:hAnsi="Malgun Gothic" w:eastAsia="Malgun Gothic" w:cs="Malgun Gothic"/>'
def hs(i, sz, before, after, color='0F766E'):
    return (f'<w:style w:type="paragraph" w:styleId="Heading{i}"><w:name w:val="heading {i}"/><w:basedOn w:val="Normal"/><w:next w:val="Normal"/><w:qFormat/>'
            f'<w:pPr><w:keepNext/><w:keepLines/><w:spacing w:before="{before}" w:after="{after}"/><w:outlineLvl w:val="{i-1}"/></w:pPr>'
            f'<w:rPr><w:b/><w:color w:val="{color}"/><w:sz w:val="{sz}"/><w:szCs w:val="{sz}"/></w:rPr></w:style>')
styles = (f'<?xml version="1.0" encoding="UTF-8" standalone="yes"?><w:styles {NS}>'
          f'<w:docDefaults><w:rPrDefault><w:rPr>{FONT}<w:sz w:val="20"/><w:szCs w:val="20"/><w:lang w:val="ko-KR" w:eastAsia="ko-KR"/></w:rPr></w:rPrDefault>'
          '<w:pPrDefault><w:pPr><w:spacing w:after="80" w:line="300" w:lineRule="auto"/></w:pPr></w:pPrDefault></w:docDefaults>'
          '<w:style w:type="paragraph" w:default="1" w:styleId="Normal"><w:name w:val="Normal"/><w:qFormat/></w:style>'
          '<w:style w:type="paragraph" w:styleId="Title"><w:name w:val="Title"/><w:basedOn w:val="Normal"/><w:qFormat/><w:pPr><w:spacing w:before="0" w:after="80"/></w:pPr><w:rPr><w:b/><w:color w:val="0F766E"/><w:sz w:val="44"/><w:szCs w:val="44"/></w:rPr></w:style>'
          + hs(1, 32, 360, 120) + hs(2, 26, 280, 80, '1C2B2B') + hs(3, 22, 220, 80, '1C2B2B') +
          '<w:style w:type="table" w:default="1" w:styleId="TableNormal"><w:name w:val="Normal Table"/><w:tblPr><w:tblInd w:w="0" w:type="dxa"/><w:tblCellMar><w:top w:w="0" w:type="dxa"/><w:left w:w="108" w:type="dxa"/><w:bottom w:w="0" w:type="dxa"/><w:right w:w="108" w:type="dxa"/></w:tblCellMar></w:tblPr></w:style>'
          '<w:style w:type="table" w:styleId="TableGrid"><w:name w:val="Table Grid"/><w:basedOn w:val="TableNormal"/></w:style></w:styles>')
footer = (f'<?xml version="1.0" encoding="UTF-8" standalone="yes"?><w:ftr {NS}><w:p><w:pPr><w:jc w:val="center"/></w:pPr>'
          '<w:r><w:rPr><w:color w:val="5B6B6B"/><w:sz w:val="18"/></w:rPr><w:fldChar w:fldCharType="begin"/></w:r>'
          '<w:r><w:rPr><w:color w:val="5B6B6B"/><w:sz w:val="18"/></w:rPr><w:instrText xml:space="preserve"> PAGE </w:instrText></w:r>'
          '<w:r><w:rPr><w:color w:val="5B6B6B"/><w:sz w:val="18"/></w:rPr><w:fldChar w:fldCharType="separate"/></w:r>'
          '<w:r><w:rPr><w:color w:val="5B6B6B"/><w:sz w:val="18"/></w:rPr><w:t>1</w:t></w:r>'
          '<w:r><w:rPr><w:color w:val="5B6B6B"/><w:sz w:val="18"/></w:rPr><w:fldChar w:fldCharType="end"/></w:r></w:p></w:ftr>')
REL = 'http://schemas.openxmlformats.org/package/2006/relationships'
files = {
    '[Content_Types].xml': '<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/><Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/><Override PartName="/word/footer1.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.footer+xml"/><Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/></Types>',
    '_rels/.rels': f'<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="{REL}"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/><Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/></Relationships>',
    'word/_rels/document.xml.rels': f'<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="{REL}"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/><Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/footer" Target="footer1.xml"/></Relationships>',
    'docProps/core.xml': '<?xml version="1.0" encoding="UTF-8" standalone="yes"?><cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>제주 러닝 코스 추천 서비스 설문 리포트</dc:title></cp:coreProperties>',
    'word/document.xml': document, 'word/styles.xml': styles, 'word/footer1.xml': footer,
}
with zipfile.ZipFile(OUT, 'w', zipfile.ZIP_DEFLATED) as z:
    for k, v in files.items():
        z.writestr(k, v)
print('만들었어요:', OUT, f'(표 {document.count("<w:tbl>")}개, 그룹 {len(groups)}개, 인사이트 {len(ins)}개, 문항 {len(D["items"])}개)')
