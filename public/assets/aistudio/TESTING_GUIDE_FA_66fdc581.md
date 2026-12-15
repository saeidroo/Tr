# راهنمای اجرای آزمون‌های پروژه

## محیط موردنیاز

- Python نسخهٔ 3.10، 3.11 یا 3.12 با معماری 64-bit
- وابستگی‌های اصلی فایل `requirements.txt` از جمله Flask

## نصب در محیط مجازی

### Windows PowerShell

```powershell
py -3.11 -m venv .venv
.\.venv\Scripts\Activate.ps1
python -m pip install --upgrade pip
python -m pip install -r requirements.txt
python -m pip check
python dependency_audit.py
python smoke_check.py
```

### Linux / macOS

```bash
python3.11 -m venv .venv
source .venv/bin/activate
python -m pip install --upgrade pip
python -m pip install -r requirements.txt
python -m pip check
python dependency_audit.py
python smoke_check.py
```

## اجرای تست‌ها

از پوشهٔ اصلی پروژه اجرا کنید:

```bash
pytest -q
```

یا:

```bash
python -m pytest -q
```

`pytest.ini` مسیر ریشهٔ پروژه را برای هر دو روش تنظیم می‌کند.

## نکته

اگر Flask یا وابستگی اصلی دیگری نصب نباشد، تست‌های API هنگام collection یا import شکست می‌خورند. این خطا را نباید با حذف تست‌ها یا ساخت mock برای Flask پنهان کرد؛ ابتدا باید وابستگی واقعی نصب و سپس تست API اجرا شود.


## نسخه 23.0.312 — مغز توالی پیش از حرکت

گزارش مستقل توالی‌های زمانی از مسیر زیر قابل دریافت است:

`/api/scout/learning/pre-move-sequences?horizon=24h&lookback_hours=24&sequence_length=3&min_samples=5&episode_cooldown_hours=24&max_gap_minutes=120&limit=30`

افق‌های مجاز: `1h`، `4h`، `24h`، `3d`، `7d`. خروجی شامل نرخ موفقیت توالی و کنترل هم‌جهت/هم‌رژیم است. کنترل، اپیزودهای معتبر بدون توالی کامل را نیز در بر می‌گیرد. اختلاف نرخ موفقیت و بازده صرفاً توصیفی است؛ تا زمان اعتبارسنجی زمانی خارج از نمونه نباید به امتیاز، وزن سیگنال یا اجازه معامله تبدیل شود.

تست هدفمند: `pytest -q tests/test_v23_0_312_storm_pre_move_sequence.py tests/test_stage0_version_contract.py`

## نسخه 23.0.313 — موفقیت خالص حرکت‌های بزرگ

آستانه‌های موفقیت خالص Storm Radar: 1h > 10%، 4h > 15%، 24h > 25%، 3d > 40% و 7d > 60%. این بازده جهت‌دار قیمت پس از کسر هزینه مرجع رفت‌وبرگشت است؛ سود واقعی حساب و Funding فیوچرز نیست. موفقیت فقط در مشاهده معتبر پایان افق ثبت می‌شود و لمس موقت هدف در طول مسیر جداگانه گزارش می‌شود.

یادگیری توالی از بازده خالص استفاده می‌کند، آزمون را روی بخش زمانی آموزش اجرا می‌کند، بخش انتهایی را Holdout نگه می‌دارد و q-value را با Benjamini–Hochberg تعدیل می‌کند. `research_candidate` فقط برچسب پژوهشی است و سیگنال یا معامله را فعال نمی‌کند.

تست منتخب: `pytest -q tests/test_v23_0_310_storm_major_move_learning.py tests/test_v23_0_311_storm_btc_relative_learning.py tests/test_v23_0_312_storm_pre_move_sequence.py tests/test_v23_0_313_storm_net_thresholds.py tests/test_stage0_version_contract.py tests/test_v23_0_309_dual_direction_and_storm.py`
