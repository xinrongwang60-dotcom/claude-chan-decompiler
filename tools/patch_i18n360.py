# -*- coding: utf-8 -*-
# wxr 2026-12-04 v3.6.0：12 语言 i18n 补齐新 key（字号/缩放/hex转换/状态提示）。
# 中文基准 + 英文，其他语言有翻译用翻译、没有用英文兜底（与 v3.5.0 既有做法一致）。
import io, glob, os

BASE = r'D:\wxr-tools\decompiler-cn\res\i18n'

# key -> (zh-CN, en, zh-TW, ja, ko, de, fr, es, pt, it, ru, vi)
KEYS = {
    'SettingsDialog.s36': ('代码字号', 'Code font size', '程式碼字號', 'コード字号', '코드 글자 크기',
                           'Code-Schriftgröße', 'Taille police code', 'Tamaño fuente código',
                           'Tamanho fonte código', 'Dimensione font codice', 'Размер шрифта кода', 'Cỡ chữ mã'),
    'SettingsDialog.s37': ('界面字号', 'UI font size', '介面字號', 'UI 字号', 'UI 글자 크기',
                           'UI-Schriftgröße', 'Taille police UI', 'Tamaño fuente UI',
                           'Tamanho fonte UI', 'Dimensione font UI', 'Размер шрифта UI', 'Cỡ chữ giao diện'),
    'SettingsDialog.s38': ('界面缩放', 'UI scale', '介面縮放', 'UI スケール', 'UI 배율',
                           'UI-Skalierung', 'Échelle UI', 'Escala UI',
                           'Escala UI', 'Scala UI', 'Масштаб UI', 'Tỷ lệ giao diện'),
    'MainFrame.s674': ('请先打开一个文本文件', 'Open a text file first', '請先開啟一個文字檔', 'テキストファイルを開いてください', '텍스트 파일을 먼저 여세요',
                       'Zuerst eine Textdatei öffnen', 'Ouvrez d\'abord un fichier texte', 'Abra primero un archivo de texto',
                       'Abra primeiro um arquivo de texto', 'Apri prima un file di testo', 'Сначала откройте текстовый файл', 'Mở một tệp văn bản trước'),
    'MainFrame.s675': ('当前标签有未保存修改，请先保存再转换', 'Save changes before converting', '目前標籤有未儲存修改，請先儲存再轉換', '未保存の変更があります。先に保存してください', '저장하지 않은 변경이 있습니다. 먼저 저장하세요',
                       'Änderungen zuerst speichern', 'Enregistrez d\'abord les modifications', 'Guarde los cambios antes de convertir',
                       'Salve as alterações antes de converter', 'Salva le modifiche prima di convertire', 'Сначала сохраните изменения', 'Lưu thay đổi trước khi chuyển đổi'),
    'MainFrame.s676': ('转换失败：内容不是有效的十六进制或文本', 'Convert failed: invalid hex or text', '轉換失敗：內容不是有效的十六進位或文字', '変換失敗：有効な16進数またはテキストではありません', '변환 실패: 유효한 16진수 또는 텍스트가 아님',
                       'Konvertierung fehlgeschlagen', 'Échec de conversion', 'Error de conversión',
                       'Falha na conversão', 'Conversione non riuscita', 'Ошибка преобразования', 'Chuyển đổi thất bại'),
    'MainFrame.s677': ('已按编码解码十六进制协议文本（', 'Decoded hex protocol text (', '已按編碼解碼十六進位協定文字（', '16進数プロトコルをデコードしました（', '16진수 프로토콜을 디코딩했습니다 (',
                       'Hex-Protokoll dekodiert (', 'Texte protocole hex décodé (', 'Texto de protocolo hex decodificado (',
                       'Texto de protocolo hex decodificado (', 'Testo protocollo hex decodificato (', 'HEX-протокол декодирован (', 'Đã giải mã văn bản giao thức hex ('),
    'MainFrame.s678': ('已按编码编码为十六进制协议文本（', 'Encoded to hex protocol text (', '已按編碼編碼為十六進位協定文字（', '16進数プロトコルにエンコードしました（', '16진수 프로토콜로 인코딩했습니다 (',
                       'In Hex-Protokoll kodiert (', 'Encodé en protocole hex (', 'Codificado a protocolo hex (',
                       'Codificado para protocolo hex (', 'Codificato in protocollo hex (', 'Закодировано в HEX-протокол (', 'Đã mã hóa sang giao thức hex ('),
    'MainFrame.s679': ('十六进制协议文本转换 (Ctrl+Shift+B)', 'Hex protocol text convert (Ctrl+Shift+B)', '十六進位協定文字轉換 (Ctrl+Shift+B)', '16進数プロトコル変換 (Ctrl+Shift+B)', '16진수 프로토콜 변환 (Ctrl+Shift+B)',
                       'Hex-Protokoll konvertieren (Strg+Umsch+B)', 'Convertir protocole hex (Ctrl+Maj+B)', 'Convertir protocolo hex (Ctrl+May+B)',
                       'Converter protocolo hex (Ctrl+Shift+B)', 'Converti protocollo hex (Ctrl+Shift+B)', 'Преобразование HEX-протокола (Ctrl+Shift+B)', 'Chuyển đổi giao thức hex (Ctrl+Shift+B)'),
}

LANGS = {
    'messages.properties': 0, 'messages_en.properties': 1, 'messages_zh-TW.properties': 2,
    'messages_ja.properties': 3, 'messages_ko.properties': 4, 'messages_de.properties': 5,
    'messages_fr.properties': 6, 'messages_es.properties': 7, 'messages_pt.properties': 8,
    'messages_it.properties': 9, 'messages_ru.properties': 10, 'messages_vi.properties': 11,
}

for fn, idx in LANGS.items():
    p = os.path.join(BASE, fn)
    s = io.open(p, encoding='utf-8').read()
    add = []
    for k, vals in KEYS.items():
        if k + '=' in s:
            continue
        add.append('%s=%s' % (k, vals[idx]))
    if add:
        if not s.endswith('\n'):
            s += '\n'
        s += '\n'.join(add) + '\n'
        io.open(p, 'w', encoding='utf-8', newline='\n').write(s)
    print(fn, 'added', len(add))
