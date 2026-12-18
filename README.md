# Spoken

話した内容をリアルタイムに表示し、止めたらAIで整形して、自動でクリップボードにコピーするAndroidアプリ。ほかのアプリで選んだテキストを整形することもできる。

- 音声認識: Gemini のライブ文字起こし
- 整形: OpenRouter 経由の LLM
- 自前のサーバーは使わない。APIキーは利用者が自分で用意し、端末に暗号化して保存する

**状態:** 開発中。今あるのは、起動するだけの空のアプリ。設計は [docs/design.md](docs/design.md) にある。

声コピ（音声認識の結果を自動でコピーするPWA。非公開）の後継。

## ビルド

JDK 17以上と、Android SDK（`platforms/android-37.2`、`build-tools`、`platform-tools`）が要る。Android Studioは要らない。

```bash
export JAVA_HOME=~/.local/opt/jdk-21   # JDKの場所
export ANDROID_HOME=~/Android/Sdk      # Android SDKの場所
./gradlew assembleDebug
$ANDROID_HOME/platform-tools/adb install -r app/build/outputs/apk/debug/app-debug.apk
```

自分の鍵で署名するときは、次の内容のファイルを `~/.config/spoken/keystore.properties` に置く。別の場所に置くなら、環境変数 `SPOKEN_KEYSTORE_PROPERTIES` に絶対パスを入れる。ファイルがなければ、`debug` はデバッグ用の鍵で署名し、`release` は署名しない。

```properties
storeFile=/絶対パス/鍵.jks
storePassword=...
keyAlias=...
keyPassword=...
```

## ライセンス

MIT
