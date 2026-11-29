# あんしん電話（phone）

詐欺電話から身を守るための Android アプリ。「着信の見張り役」（着信の選別アプリ、ROLE_CALL_SCREENING）として動く。
電話をかける・受ける・**録音は、端末の標準の電話アプリ**で行う（v0.2.0 から。v0.1.x は電話アプリそのものだった）。

## できること
| 機能 | 内容 |
|---|---|
| **海外からの着信のブロック（主目的）** | 電話帳にも許可リストにもない海外番号（SIM の国以外の国番号）からの着信を、鳴らさずに切る。音なしの通知でお知らせ。連絡先の許可がなくてもブロックする（そのときは許可リスト以外すべて） |
| 非通知の拒否 | 設定でオン（既定はオフ） |
| 知らない番号の注意（既定オフ） | オンにすると、電話帳にない国内番号から着信したとき、画面の上に「⚠ ○○ から着信」と詐欺の見分け方・録音のすすめを出す（90 秒で消える）。国内の着信はブロックしない |
| 見守り画面 | 見守りの状態（緑＝見守り中／赤＝設定が必要）、拒否した数（今日・7日間・これまで）、録音のやり方、守りかたの設定、最近拒否した着信 |
| 拒否の記録・許可リスト | 拒否した着信の一覧から、許可リストへの追加・かけ直し |
| アプリ内アップデート | このリポジトリの Releases を 1 日ごとに確認して入れる |

## 録音について
録音は標準の電話アプリ（Google の「電話」）の「録音」ボタンで行う。
後から入れたアプリは Android の決まりで通話の音声そのものを録れない（`CAPTURE_AUDIO_OUTPUT` はシステムアプリ専用）ため。
標準アプリの録音は、始めると相手に「この通話は録音されています」と流れる。

## 使い始め
1. APK を入れて開き、「着信の見張り役（迷惑電話アプリ）」にこのアプリを選ぶ
2. 連絡先と通知の許可をする（連絡先を許可すると、電話帳にある海外の知り合いは通す）
3. 前の版で「既定の電話アプリ」にしていたら、標準の電話アプリに戻す（見守り画面に案内が出る）

## 作り
- Kotlin ＋ Jetpack Compose（Material 3）。minSdk 29 / targetSdk 36
- `screening/`：CallScreeningService（着信の選別と注意）、海外番号の判定（libphonenumber）、拒否の記録
- `ui/`：見守り画面、拒否した着信、許可リスト、アップデート
- `update/`：アプリ内アップデート（GitHub Releases、SHA-256・署名を確認して PackageInstaller で入れる）

## ビルド
```
./gradlew testDebugUnitTest assembleDebug
```
リリース版は環境変数 `KEYSTORE_FILE`・`KEYSTORE_PASSWORD`・`KEY_ALIAS`・`KEY_PASSWORD` で署名する。署名鍵はこのリポジトリには置かない（公開リポジトリのため）。

## リリース
1. `VERSION` を上げる（`1.2.3` の形。versionCode は 主×10000＋副×100＋修正）
2. GitHub Actions の **Release** を手動実行する（`main` に `VERSION` の変更を push しても動く）
3. テスト → 署名付き APK → 署名の指紋を確認 → Release `v<版>` に `Phone.apk`・`Phone-v<版>.apk`・`Phone.apk.sha256` を置く

最新版の直リンク：https://github.com/Barista9409/phone/releases/latest/download/Phone.apk

必要な GitHub Secrets：`KEYSTORE_BASE64`・`KEYSTORE_PASSWORD`・`KEY_ALIAS`・`KEY_PASSWORD`

## ライセンス（使っている部品）
- libphonenumber：Apache License 2.0
- AndroidX・Jetpack Compose・Kotlin コルーチン：Apache License 2.0
