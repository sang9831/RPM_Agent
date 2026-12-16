"""문항별 집계를 docs/report.xlsx 로 만든다. 표 숫자를 고치면 비율과 차트가 같이 바뀐다.
필요: pip install xlsxwriter, node
사용: python scripts/survey/build_xlsx.py   (docs/report.html 의 집계를 node 로 뽑아서 쓴다)
"""
import json, os, re, subprocess, tempfile
import xlsxwriter

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), '..', '..'))
HTML = os.path.join(ROOT, 'docs', 'report.html')
OUT = os.path.join(ROOT, 'docs', 'report.xlsx')

tmp = os.path.join(tempfile.gettempdir(), 'report_export.json')
subprocess.run(['node', os.path.join(ROOT, 'scripts', 'survey', 'export_data.js'), HTML, tmp], check=True, stdout=subprocess.DEVNULL)
data = json.load(open(tmp, encoding='utf-8'))
synthetic = '[가상응답]' in open(HTML, encoding='utf-8').read()

def clean(l):
    return re.sub(r'\s*[(（][^)）]*[)）]', '', l).strip()

wb = xlsxwriter.Workbook(OUT)
wb.set_properties({'title': '제주 러닝 코스 추천 서비스 설문 집계'})
F = 'Malgun Gothic'
fmt = lambda **k: wb.add_format({'font_name': F, 'font_size': 10, 'valign': 'vcenter', **k})
f_title = fmt(bold=True, font_size=14)
f_sub = fmt(font_color='#5b6b6b')
f_head = fmt(bold=True, bg_color='#0f766e', font_color='#ffffff', border=1, align='center')
f_txt = fmt(border=1, text_wrap=True)
f_num = fmt(border=1, num_format='0', bg_color='#fff8e1')
f_dec = fmt(border=1, num_format='0.00', bg_color='#fff8e1')
f_pct = fmt(border=1, num_format='0%')
f_calc = fmt(border=1, num_format='0')
f_note = fmt(font_color='#9a3412', bold=True)
f_link = fmt(font_color='#0563c1', underline=1, border=1)
f_b = fmt(border=1, bold=True)
f_nin = fmt(border=1, num_format='0', bg_color='#fff8e1', bold=True)
f_dim = fmt(font_color='#5b6b6b', font_size=9)

idx = wb.add_worksheet('목록')
sheets = {q['id']: wb.add_worksheet(q['id']) for q in data['items']}
NOTE = '테스트용: 가상 응답 기준이라 실제 사용자 의견이 아니에요.'
COLOR = '#0f766e'
FONT9 = {'name': F, 'size': 9}

for q in data['items']:
    ws = sheets[q['id']]
    rows, k = q['rows'], q['kind']
    ws.write(0, 0, f"{q['id']}. {q['title']}", f_title)
    ws.write(1, 0, ' · '.join(x for x in [q['sec'], q['meta']] if x), f_sub)
    if synthetic:
        ws.write(1, 6, NOTE, f_note)
    ws.write(2, 0, '응답 수', f_b)
    ws.write_number(2, 1, q['n'], f_nin)
    ws.write(2, 2, '← 노란 칸의 숫자를 고치면 비율과 차트가 바뀌어요', f_dim)
    r0 = 4
    n = len(rows)
    last = r0 + n
    if k == 'grid':
        for c, h in enumerate(['항목', '평균 점수(1~5)', '4점 이상 응답', '4점 이상 비율']): ws.write(r0, c, h, f_head)
        for i, r in enumerate(rows):
            x = r0 + 1 + i
            ws.write(x, 0, r['label'], f_txt)
            ws.write_number(x, 1, round(r['mean'], 4), f_dec)
            ws.write_number(x, 2, r['high'], f_num)
            ws.write_formula(x, 3, f'=IF($B$3=0,0,C{x+1}/$B$3)', f_pct)
        ws.set_column(0, 0, 30); ws.set_column(1, 3, 15)
    elif k == 'text':
        for c, h in enumerate(['주제', '건수', '비율', '성격', '대표 답변']): ws.write(r0, c, h, f_head)
        tone = {'pos': '긍정', 'neg': '아쉬움', 'neu': '중립'}
        for i, r in enumerate(rows):
            x = r0 + 1 + i
            ws.write(x, 0, r['label'], f_txt)
            ws.write_number(x, 1, r['count'], f_num)
            ws.write_formula(x, 2, f'=IF($B$3=0,0,B{x+1}/$B$3)', f_pct)
            ws.write(x, 3, tone.get(r['tone'], ''), f_txt)
            ws.write(x, 4, ' / '.join(r['quotes']), f_txt)
        ws.set_column(0, 0, 34); ws.set_column(1, 3, 9); ws.set_column(4, 4, 50)
        ws.write(last + 2, 0, '주제는 키워드 규칙으로 묶었어요. 건수를 고치면 차트도 바뀌어요.', f_dim)
    else:
        for c, h in enumerate(['항목', '응답 수', '비율', '원래 보기 문구']): ws.write(r0, c, h, f_head)
        for i, r in enumerate(rows):
            x = r0 + 1 + i
            short = clean(r['label'])
            ws.write(x, 0, short, f_txt)
            ws.write_number(x, 1, r['count'], f_num)
            ws.write_formula(x, 2, f'=IF($B$3=0,0,B{x+1}/$B$3)', f_pct)
            ws.write(x, 3, r['label'] if short != r['label'] else '', f_txt)
        ws.set_column(0, 0, 34); ws.set_column(1, 2, 9); ws.set_column(3, 3, 40)
        if q.get('multi'):
            ws.write(last + 2, 0, '복수 선택이라 비율의 합이 100%를 넘을 수 있어요.', f_dim)

    cats = [q['id'], r0 + 1, 0, last, 0]
    vals = [q['id'], r0 + 1, 1, last, 1]
    height = max(280, 30 * n + 110)
    if k == 'donut':
        ch = wb.add_chart({'type': 'doughnut'})
        ch.add_series({'name': q['id'], 'categories': cats, 'values': vals,
                       'data_labels': {'percentage': True, 'font': FONT9}})
        ch.set_hole_size(55)
        ch.set_legend({'position': 'right', 'font': FONT9})
    elif k == 'col':
        ch = wb.add_chart({'type': 'column'})
        ch.add_series({'name': '응답 수', 'categories': cats, 'values': vals, 'fill': {'color': COLOR}, 'gap': 60,
                       'data_labels': {'value': True, 'font': FONT9}})
        ch.set_legend({'none': True})
        ch.set_x_axis({'num_font': FONT9})
        ch.set_y_axis({'min': 0, 'major_gridlines': {'visible': True, 'line': {'color': '#e1e8e8'}}})
    else:
        ch = wb.add_chart({'type': 'bar'})
        ch.add_series({'name': {'grid': '평균 점수', 'text': '건수'}.get(k, '응답 수'), 'categories': cats, 'values': vals,
                       'fill': {'color': COLOR}, 'gap': 50,
                       'data_labels': {'value': True, 'num_format': '0.00' if k == 'grid' else '0', 'font': FONT9}})
        ch.set_legend({'none': True})
        ch.set_y_axis({'reverse': True, 'num_font': FONT9})
        xa = {'min': 0, 'major_gridlines': {'visible': True, 'line': {'color': '#e1e8e8'}}}
        if k == 'grid': xa['max'] = 5
        ch.set_x_axis(xa)
    ch.set_title({'name': f"{q['id']} 집계", 'name_font': {'name': F, 'size': 11}})
    ch.set_size({'width': 560, 'height': height})
    ws.insert_chart(3, 6 if k == 'text' else 5, ch)
    ws.freeze_panes(r0 + 1, 0)

idx.write(0, 0, '제주 러닝 코스 추천 서비스 설문 집계', f_title)
idx.write(1, 0, f"응답 {data['n']}건 · 문항별 시트마다 표와 차트가 연결돼 있어요. 노란 칸의 숫자를 고치면 비율과 차트가 바뀌어요.", f_sub)
if synthetic:
    idx.write(2, 0, NOTE, f_note)
for c, h in enumerate(['문항', '영역', '질문', '유형', '응답 수']): idx.write(4, c, h, f_head)
kn = {'donut': '원형', 'col': '세로 막대', 'bar': '가로 막대', 'grid': '평균 점수', 'text': '주관식 묶음'}
for i, q in enumerate(data['items']):
    x = 5 + i
    idx.write_url(x, 0, f"internal:'{q['id']}'!A1", f_link, q['id'])
    idx.write(x, 1, q['sec'], f_txt)
    idx.write(x, 2, q['title'], f_txt)
    idx.write(x, 3, kn.get(q['kind'], q['kind']), f_txt)
    idx.write_formula(x, 4, f"='{q['id']}'!B3", f_calc, q['n'])
idx.set_column(0, 0, 8); idx.set_column(1, 1, 24); idx.set_column(2, 2, 70); idx.set_column(3, 4, 12)
idx.freeze_panes(5, 0)
idx.activate()
wb.close()
print('만들었어요:', OUT, f"({len(data['items'])}개 문항 시트 + 목록)")
