#!/usr/bin/env python3
"""One-time Sorae namespace migration. Run from a clean checkout of main."""
import argparse
import re
import subprocess
import sys
from pathlib import Path
import zipfile
import io

ROOT = Path(__file__).resolve().parents[1]
OLD = "bit" + "chord"
BRAND = re.compile(OLD, re.IGNORECASE)
EXTENSIONS = {".kt", ".kts", ".java", ".xml", ".cpp", ".cc", ".c", ".h",
              ".map", ".pro", ".gradle", ".go", ".mod", ".sh", ".service",
              ".yaml", ".yml", ".json", ".properties", ".config", ".md", ".txt",
              ".py", ".svg", ".bat", ".example"}
OLD_MODULE = "github.com/KabirSinghBhatia/" + "Bit" + "Chord/backend"
NEW_MODULE = "github.com/keiphotojapan-gif/Sorae/backend"
OLD_RELEASE = "https://github.com/Team" + "Bit" + "Chord/" + "Bit" + "Chord"
OLD_DEFAULT = "https://" + OLD + "-listen-together.onrender.com"
NEW_DEFAULT = "https://sorae-unconfigured.invalid"
URL = re.compile(r"""https?://[^\s"'<>\\)]+""")
# Real third-party endpoints and externally defined addon protocol fields
# are not new Sorae services or credentials. Keep these spellings intact.
EXTERNAL_HOST = re.compile(
    r"(?:[a-z0-9-]+\.)*(?:jam\.|api\.)?" + OLD +
    r"(?:\.kushagrasingh\.in|-listen-together\.onrender\.com)", re.I)
WIRE = re.compile(
    r"X-Bit" + r"Chord-(?:Token|Proof)|" + OLD + 
    r"-addon-proof/v1|" + OLD + r"Auth", re.I)
ATTRIBUTION = re.compile(
    r"copyright|spdx-license|licen[cs]e|attribution|modified for|adapted from|"
    r"derived from|original author|upstream credit|all rights reserved", re.I)
COMMENT = re.compile(r"^\s*(?://|/\*|\*|#|<!--)")
PROTECTED_NAMES = {"LICENSE", "COPYING", "NOTICE", "COPYRIGHT", "AUTHORS"}

def git(*args):
    return subprocess.check_output(["git", "-C", str(ROOT), *args])

def replace_brand(match):
    word = match.group(0)
    if word.isupper():
        return "SORAE"
    if word.islower():
        return "sorae"
    return "Sorae"

def rename(text):
    return BRAND.sub(replace_brand, text)

def protected(path):
    upper = path.name.upper()
    return (path.parts[0] in {"licenses", ".github"}
            or upper.startswith(tuple(PROTECTED_NAMES))
            or path.as_posix() == "native/third_party/README.md"
            or path.as_posix() == "tools/sorae-migrate.py"
            or path.as_posix() == "docs/SORAE_MIGRATION.md")

def update_line(line, path):
    if COMMENT.match(line) and ATTRIBUTION.search(line):
        return line
    # Go module and deployment refer to this repository after migration.
    line = line.replace(OLD_MODULE, NEW_MODULE)
    if path.as_posix().startswith("backend/deploy/"):
        line = line.replace(OLD_RELEASE + ".git",
                            "https://github.com/keiphotojapan-gif/Sorae.git")
    if path.name == "build.gradle.kts":
        line = line.replace(OLD_DEFAULT, NEW_DEFAULT)
    # Keep URLs intact (dependencies, provider domains, original credits).
    # Protect bare external hostnames and the addon verification wire format.
    spans = [(m.start(), m.end()) for pattern in (URL, EXTERNAL_HOST, WIRE)
             for m in pattern.finditer(line)]
    if "WWW-Authenticate" in line or (
        path.name in {"AddonAuth.kt", "AddonClient.kt", "AddonModels.kt"}
        and re.search(r'["\x27]Bit' + r'Chord["\x27]', line)
    ):
        spans += [(m.start(), m.end()) for m in BRAND.finditer(line)
                  if not line[max(0, m.start()-10):m.start()].endswith("com.music.")]
    # Desktop Connect v1 domain separation and mDNS service type are wire constants.
    # Keep them byte-for-byte identical to the compatible desktop implementation.
    if path.name in {"ConnectCrypto.kt", "ConnectProtocol.kt"}:
        spans += [(m.start(), m.end()) for m in re.finditer(
            OLD + r"-connect/v1|_" + OLD + r"\._tcp", line, re.I)]
    merged = []
    for start, end in sorted(spans):
        if merged and start <= merged[-1][1]:
            merged[-1] = (merged[-1][0], max(end, merged[-1][1]))
        else:
            merged.append((start, end))
    result, pos = [], 0
    for start, end in merged:
        result.extend((rename(line[pos:start]), line[start:end]))
        pos = end
    result.append(rename(line[pos:]))
    return "".join(result)


# Restore the missing localized entries removed during the public-facing rename.
# Keep full resource-key coverage rather than bypassing LocaleStringsTest.
LOCALE_KEYS = ["saved_to_bitchord_folder","listen_together_official_server_dialog_message","onboarding_title","connect_subtitle","connect_visible_subtitle","connect_how_to_pair","connect_download_pc"]
LOCALE_TEXT = {
  "de": [
    "Im Musikordner gespeichert",
    "Diese Gruppe verwendet den konfigurierten Standardserver. Zum Standardserver wechseln und Gruppe %1$s beitreten?",
    "Deine Musik in Sorae",
    "Wiedergabe über eine kompatible Desktop-App per WLAN, Hotspot oder USB",
    "Nur gekoppelte PCs in diesem Netzwerk können dieses Telefon steuern.",
    "Öffne auf dem PC Devices → Pair a phone und bestätige hier den Code.",
    "Informationen zur Desktop-App"
  ],
  "es": [
    "Guardado en la carpeta de música",
    "Este grupo usa el servidor predeterminado configurado. ¿Cambiar a ese servidor y unirse al grupo %1$s?",
    "Tu música en Sorae",
    "Reproduce en una aplicación de escritorio compatible por Wi-Fi, punto de acceso o USB",
    "Solo los PC emparejados de esta red pueden controlar este teléfono.",
    "En el PC, abre Devices → Pair a phone y acepta el código aquí.",
    "Información de la aplicación de escritorio"
  ],
  "fr": [
    "Enregistré dans le dossier Musique",
    "Ce groupe utilise le serveur par défaut configuré. Passer à ce serveur et rejoindre le groupe %1$s ?",
    "Votre musique dans Sorae",
    "Lecture sur une application de bureau compatible via Wi-Fi, partage de connexion ou USB",
    "Seuls les ordinateurs associés sur ce réseau peuvent contrôler ce téléphone.",
    "Sur le PC, ouvrez Devices → Pair a phone puis confirmez le code ici.",
    "Informations sur l’application de bureau"
  ],
  "fa": [
    "در پوشه موسیقی ذخیره شد",
    "این گروه از سرور پیش‌فرض تنظیم‌شده استفاده می‌کند. به سرور پیش‌فرض بروید و به گروه %1$s بپیوندید؟",
    "موسیقی شما در Sorae",
    "پخش در برنامه رایانه سازگار از طریق وای‌فای، نقطه اتصال یا USB",
    "فقط رایانه‌های جفت‌شده در این شبکه می‌توانند گوشی را کنترل کنند.",
    "در رایانه Devices → Pair a phone را باز کنید و کد را اینجا تأیید کنید.",
    "اطلاعات برنامه رایانه"
  ],
  "he": [
    "נשמר בתיקיית המוזיקה",
    "קבוצה זו משתמשת בשרת ברירת המחדל שהוגדר. לעבור לשרת זה ולהצטרף לקבוצה %1$s?",
    "המוזיקה שלך ב-Sorae",
    "השמעה באפליקציית מחשב תואמת דרך Wi-Fi, נקודה חמה או USB",
    "רק מחשבים ששויכו ברשת זו יכולים לשלוט בטלפון.",
    "במחשב פתחו Devices → Pair a phone ואשרו את הקוד כאן.",
    "מידע על אפליקציית המחשב"
  ],
  "hi": [
    "संगीत फ़ोल्डर में सहेजा गया",
    "यह समूह कॉन्फ़िगर किए गए डिफ़ॉल्ट सर्वर का उपयोग करता है। उस सर्वर पर जाकर समूह %1$s में शामिल हों?",
    "आपका संगीत Sorae में",
    "Wi-Fi, हॉटस्पॉट या USB से संगत डेस्कटॉप ऐप पर चलाएँ",
    "इस नेटवर्क पर केवल पेयर किए गए PC फ़ोन को नियंत्रित कर सकते हैं।",
    "PC पर Devices → Pair a phone खोलें और यहाँ कोड स्वीकार करें।",
    "डेस्कटॉप ऐप की जानकारी"
  ],
  "id": [
    "Disimpan di folder musik",
    "Grup ini menggunakan server bawaan yang dikonfigurasi. Beralih ke server tersebut dan bergabung dengan grup %1$s?",
    "Musikmu di Sorae",
    "Putar di aplikasi desktop yang kompatibel melalui Wi-Fi, hotspot, atau USB",
    "Hanya PC yang dipasangkan di jaringan ini yang dapat mengendalikan ponsel.",
    "Di PC, buka Devices → Pair a phone dan terima kode di sini.",
    "Informasi aplikasi desktop"
  ],
  "it": [
    "Salvato nella cartella Musica",
    "Questo gruppo usa il server predefinito configurato. Passare a quel server e unirsi al gruppo %1$s?",
    "La tua musica in Sorae",
    "Riproduci su una app desktop compatibile tramite Wi-Fi, hotspot o USB",
    "Solo i PC associati su questa rete possono controllare il telefono.",
    "Sul PC, apri Devices → Pair a phone e conferma qui il codice.",
    "Informazioni sulla app desktop"
  ],
  "ko": [
    "음악 폴더에 저장됨",
    "이 그룹은 설정된 기본 서버를 사용합니다. 해당 서버로 전환하고 그룹 %1$s에 참여하시겠습니까?",
    "나의 음악, Sorae에서",
    "Wi-Fi, 핫스팟 또는 USB로 호환 데스크톱 앱에서 재생",
    "이 네트워크에서 페어링한 PC만 휴대전화를 제어할 수 있습니다.",
    "PC에서 Devices → Pair a phone을 열고 여기에서 코드를 승인하세요.",
    "데스크톱 앱 정보"
  ],
  "pl": [
    "Zapisano w folderze muzyki",
    "Ta grupa korzysta ze skonfigurowanego serwera domyślnego. Przełączyć na ten serwer i dołączyć do grupy %1$s?",
    "Twoja muzyka w Sorae",
    "Odtwarzaj w zgodnej aplikacji komputerowej przez Wi-Fi, hotspot lub USB",
    "Tylko sparowane komputery w tej sieci mogą sterować telefonem.",
    "Na komputerze otwórz Devices → Pair a phone i zatwierdź kod tutaj.",
    "Informacje o aplikacji komputerowej"
  ],
  "pt": [
    "Guardado na pasta de música",
    "Este grupo utiliza o servidor padrão configurado. Mudar para esse servidor e entrar no grupo %1$s?",
    "A sua música no Sorae",
    "Reproduza numa aplicação de computador compatível por Wi-Fi, hotspot ou USB",
    "Apenas os computadores emparelhados nesta rede podem controlar o telefone.",
    "No PC, abra Devices → Pair a phone e confirme o código aqui.",
    "Informações sobre a aplicação de computador"
  ],
  "ru": [
    "Сохранено в папке музыки",
    "Эта группа использует настроенный сервер по умолчанию. Переключиться на него и присоединиться к группе %1$s?",
    "Ваша музыка в Sorae",
    "Воспроизводите в совместимом приложении для ПК по Wi-Fi, через точку доступа или USB",
    "Только сопряжённые компьютеры в этой сети могут управлять телефоном.",
    "На ПК откройте Devices → Pair a phone и подтвердите код здесь.",
    "Информация о приложении для ПК"
  ],
  "sv": [
    "Sparat i musikmappen",
    "Gruppen använder den konfigurerade standardservern. Byta till den servern och gå med i grupp %1$s?",
    "Din musik i Sorae",
    "Spela upp i en kompatibel datorapp via Wi-Fi, hotspot eller USB",
    "Endast parkopplade datorer i nätverket kan styra telefonen.",
    "Öppna Devices → Pair a phone på datorn och godkänn koden här.",
    "Information om datorappen"
  ],
  "th": [
    "บันทึกในโฟลเดอร์เพลงแล้ว",
    "กลุ่มนี้ใช้เซิร์ฟเวอร์เริ่มต้นที่ตั้งค่าไว้ ต้องการสลับไปยังเซิร์ฟเวอร์นั้นและเข้าร่วมกลุ่ม %1$s หรือไม่",
    "เพลงของคุณใน Sorae",
    "เล่นผ่านแอปเดสก์ท็อปที่รองรับด้วย Wi-Fi ฮอตสปอต หรือ USB",
    "เฉพาะคอมพิวเตอร์ที่จับคู่ในเครือข่ายนี้เท่านั้นที่ควบคุมโทรศัพท์ได้",
    "เปิด Devices → Pair a phone บนพีซี แล้วยืนยันรหัสที่นี่",
    "ข้อมูลแอปเดสก์ท็อป"
  ],
  "tr": [
    "Müzik klasörüne kaydedildi",
    "Bu grup yapılandırılmış varsayılan sunucuyu kullanıyor. Bu sunucuya geçip %1$s grubuna katılmak ister misiniz?",
    "Müziğiniz Sorae içinde",
    "Wi-Fi, erişim noktası veya USB üzerinden uyumlu masaüstü uygulamasında oynatın",
    "Bu ağda yalnızca eşleştirilmiş bilgisayarlar telefonu kontrol edebilir.",
    "Bilgisayarda Devices → Pair a phone bölümünü açın ve kodu burada onaylayın.",
    "Masaüstü uygulaması bilgileri"
  ],
  "vi": [
    "Đã lưu vào thư mục nhạc",
    "Nhóm này sử dụng máy chủ mặc định đã cấu hình. Chuyển sang máy chủ đó và tham gia nhóm %1$s?",
    "Âm nhạc của bạn trong Sorae",
    "Phát trên ứng dụng máy tính tương thích qua Wi-Fi, điểm phát sóng hoặc USB",
    "Chỉ máy tính đã ghép đôi trên mạng này mới có thể điều khiển điện thoại.",
    "Trên máy tính, mở Devices → Pair a phone và xác nhận mã tại đây.",
    "Thông tin ứng dụng máy tính"
  ],
  "zh": [
    "已保存到音乐文件夹",
    "此群组使用已配置的默认服务器。切换到该服务器并加入群组 %1$s？",
    "你的音乐，尽在 Sorae",
    "通过 Wi-Fi、热点或 USB 在兼容的桌面应用中播放",
    "仅此网络中已配对的电脑可以控制手机。",
    "在电脑上打开 Devices → Pair a phone，然后在此确认代码。",
    "桌面应用信息"
  ],
  "zh-rTW": [
    "已儲存至音樂資料夾",
    "此群組使用已設定的預設伺服器。切換至該伺服器並加入群組 %1$s？",
    "你的音樂，盡在 Sorae",
    "透過 Wi-Fi、熱點或 USB 在相容的桌面應用程式中播放",
    "只有此網路中已配對的電腦可以控制手機。",
    "在電腦上開啟 Devices → Pair a phone，然後在此確認代碼。",
    "桌面應用程式資訊"
  ],
  "b+zh+Hant": [
    "已儲存至音樂資料夾",
    "此群組使用已設定的預設伺服器。切換至該伺服器並加入群組 %1$s？",
    "你的音樂，盡在 Sorae",
    "透過 Wi-Fi、熱點或 USB 在相容的桌面應用程式中播放",
    "只有此網路中已配對的電腦可以控制手機。",
    "在電腦上開啟 Devices → Pair a phone，然後在此確認代碼。",
    "桌面應用程式資訊"
  ],
  "zh-rHK": [
    "已儲存至音樂資料夾",
    "此群組使用已設定的預設伺服器。切換至該伺服器並加入群組 %1$s？",
    "你的音樂，盡在 Sorae",
    "透過 Wi-Fi、熱點或 USB 在相容的桌面應用程式中播放",
    "只有此網路中已配對的電腦可以控制手機。",
    "在電腦上開啟 Devices → Pair a phone，然後在此確認代碼。",
    "桌面應用程式資訊"
  ]
}

def restore_localized_strings(result, path):
    if path.parent.parent.as_posix() != "app/src/main/res" or path.name != "strings.xml":
        return result
    qualifier = path.parent.name.removeprefix("values-")
    row = LOCALE_TEXT.get(qualifier)
    if row is None:
        return result
    from xml.sax.saxutils import escape
    additions = []
    for original, value in zip(LOCALE_KEYS, row):
        key = rename(original)
        if re.search(r'<string\b[^>]*\bname="' + re.escape(key) + r'"', result):
            continue
        value = escape(value).replace("'", "\\'")
        additions.append(f'    <string name="{key}">{value}</string>')
    if additions:
        result = result.replace("</resources>", "\n" + "\n".join(additions) + "\n</resources>", 1)
    return result

def update_text(text, path):
    result = "".join(update_line(line, path)
                     for line in text.splitlines(keepends=True))
    # A blank CI property must not crash URL validation or select an
    # upstream server. Keep a deliberately non-resolving default instead.
    if path.as_posix() in {"app/build.gradle.kts", "tv/build.gradle.kts"}:
        result = result.replace(
            ').trim().trimEnd(\'/\')', ').trim().trimEnd(\'/\')',
        )
        # Only attach the fallback to the expression containing our placeholder.
        marker = '?: "' + NEW_DEFAULT + '"'
        if marker in result:
            start = result.index(marker)
            tail = result[start:]
            tail = re.sub(r"(\)\.trim\(\)\.trimEnd\('/'\))(?!\.ifBlank)",
                          r'\1.ifBlank { "' + NEW_DEFAULT + '" }',
                          tail, count=1)
            result = result[:start] + tail
    return restore_localized_strings(result, path)

def tracked():
    return [Path(p.decode("utf-8")) for p in
            git("ls-files", "-z").split(b"\x00") if p]

def candidate(path):
    return not protected(path) and (
        path.suffix.lower() in EXTENSIONS
        or path.name in {"CMakeLists.txt", "Caddyfile", "gradlew"}
        or BRAND.search(path.as_posix()) is not None)

def check_prebuilt(paths):
    # A compiled bridge cannot be renamed by editing source text alone.
    # Block rather than silently shipping an incompatible JNI library.
    for path in paths:
        if path.suffix in {".so", ".aar", ".jar"}:
            data = (ROOT / path).read_bytes()
            if path.suffix == ".so":
                if ("Java_com_music_" + OLD).encode() in data:
                    raise RuntimeError(f"Prebuilt JNI binding requires rebuild: {path}")
            else:
                with zipfile.ZipFile(io.BytesIO(data)) as archive:
                    names = archive.namelist()
                    if any("com/music/" + OLD + "/" in x for x in names):
                        raise RuntimeError(f"Prebuilt package requires rebuild: {path}")
                    for member in (x for x in names if x.endswith(".jar")):
                        with zipfile.ZipFile(io.BytesIO(archive.read(member))) as jar:
                            if any("com/music/" + OLD + "/" in x for x in jar.namelist()):
                                raise RuntimeError(f"Prebuilt package requires rebuild: {path}:{member}")

def self_test():
    p = Path("app/src/main/java/example.kt")
    assert update_line("package com.music." + OLD + "\n", p) == "package com.music.sorae\n"
    assert update_line("Java_com_music_" + OLD + "_Native", p) == "Java_com_music_sorae_Native"
    assert update_line("class Bit" + "ChordApplication", p) == "class SoraeApplication"
    assert update_line("const val k = \"BIT" + "CHORD_NATIVE_DIR\"", p) == 'const val k = "SORAE_NATIVE_DIR"'
    assert update_line("// Copyright Bit" + "Chord", p) == "// Copyright Bit" + "Chord"
    assert update_line('val url = "' + OLD_RELEASE + '"', p) == 'val url = "' + OLD_RELEASE + '"'
    assert update_line('val key = "X-Bit' + 'Chord-Token"', p) == 'val key = "X-Bit' + 'Chord-Token"'
    assert update_line(OLD_MODULE, Path("backend/go.mod")) == NEW_MODULE
    ctx = 'private const val PAIR_CONTEXT = "' + OLD + '-connect/v1 pair"'
    assert update_line(ctx, Path("ConnectCrypto.kt")) == ctx
    service = 'const val SERVICE_TYPE = "_' + OLD + '._tcp"'
    assert update_line(service, Path("ConnectProtocol.kt")) == service
    loc = restore_localized_strings("<resources>\n</resources>\n",
                                    Path("app/src/main/res/values-de/strings.xml"))
    assert all('name="' + rename(key) + '"' in loc for key in LOCALE_KEYS)
    print("Migration transform self-tests passed.")

def main():
    parser = argparse.ArgumentParser()
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--plan", action="store_true")
    mode.add_argument("--apply", action="store_true")
    mode.add_argument("--self-test", action="store_true")
    args = parser.parse_args()
    self_test()
    if args.self_test:
        return
    if git("status", "--porcelain").strip():
        raise RuntimeError("Refusing to migrate a dirty checkout.")
    paths = tracked()
    check_prebuilt(paths)
    operations = []
    targets = set()
    for path in paths:
        target = Path(rename(path.as_posix())) if not protected(path) else path
        if target in targets:
            raise RuntimeError(f"Destination collision: {target}")
        targets.add(target)
        data = (ROOT / path).read_bytes()
        updated = data
        if candidate(path):
            try:
                text = data.decode("utf-8")
            except UnicodeDecodeError:
                if target != path:
                    raise RuntimeError(f"Non-text renamed file requires review: {path}")
            else:
                updated = update_text(text, path).encode("utf-8")
        if updated != data or target != path:
            operations.append((path, target, updated))
    print(f"Plan: {len(operations)} modified/moved files; "
          f"{sum(a != b for a,b,_ in operations)} renamed files.")
    for path, target, _ in operations:
        if path != target:
            print(f"{path} -> {target}")
    if not args.apply:
        return
    for path, target, data in operations:
        src, dst = ROOT / path, ROOT / target
        if path != target:
            dst.parent.mkdir(parents=True, exist_ok=True)
            src.rename(dst)
        dst.write_bytes(data)
    # Empty directories are not tracked by Git. Stage all moves and contents.
    subprocess.run(["git", "-C", str(ROOT), "add", "-A"], check=True)
    subprocess.run(["git", "-C", str(ROOT), "diff", "--cached", "--check"], check=True)
    # All protected legal files must be byte-for-byte unchanged.
    changed = [Path(p.decode("utf-8")) for p in
               git("diff", "--cached", "--name-only", "-z").split(b"\x00") if p]
    if any(protected(p) for p in changed):
        raise RuntimeError("A protected file changed.")
    for path in tracked():
        if not protected(path) and BRAND.search(path.as_posix()):
            raise RuntimeError(f"Unmigrated tracked path: {path}")
    print("Static rename and protected-file checks passed.")

if __name__ == "__main__":
    main()
