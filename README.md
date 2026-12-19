# Spoken

話した内容をリアルタイムに表示し、止めたらAIで整形して、自動でクリップボードにコピーするAndroidアプリ。ほかのアプリで選んだテキストを整形することもできる。

- 音声認識: Gemini のライブ文字起こし
- 整形: OpenRouter 経由の LLM
- 自前のサーバーは使わない。APIキーは利用者が自分で用意し、端末に暗号化して保存する

**状態:** 開発中。今使えるのは、ほかのアプリで選んだ文の整形まで。音声入力はまだない。設計は [docs/design.md](docs/design.md) にある。

声コピ（音声認識の結果を自動でコピーするPWA。非公開）の後継。

## 目次

- [使い方](#使い方)
- [APIキーとデータの扱い](#apiキーとデータの扱い)
- [ビルド](#ビルド)
- [ライセンス](#ライセンス)

## 使い方

Android 14以降で動く。

### OpenRouterのAPIキーを用意する

1. [OpenRouter](https://openrouter.ai/) のアカウントを作り、クレジットを入れる。
2. [APIキーのページ](https://openrouter.ai/keys) でSpoken専用のキーを作る。**金額の上限（credit limit）を必ず設定する。** 漏れたときに使われる額を、上限までに抑えられる。
3. キーは作った直後に一度だけ表示される。コピーして、Spokenの設定画面に貼り付けて保存する。

使うモデルは設定画面で変えられる。既定は `google/gemini-3.5-flash-lite`。

### 選んだ文を整形する

1. ほかのアプリで文字を選ぶ。
2. 出てきたメニューから「Spoken: Polish」を選ぶ。見えないときは、メニューの「︙」の中を探す。
3. 整形した文を確かめて、「置き換える」か「コピー」を選ぶ。

- 「置き換える」は、入力欄など、編集できる文字を選んだときだけ出る。
- 15秒以内に終わらなければエラーを出す。どの失敗でも、元の文は変えない。
- このメニューに対応していないアプリでは、項目が出ない。Galaxy S26では、ChromeとLINEに出て、GmailとClaudeには出なかった。
- Galaxy（One UI）には、メニューに出すアプリを選ぶ設定画面がある。項目が出ないときは、メニューから開けるその画面で、Spokenが選ばれているか確かめる。

よく間違われる語は、設定画面の用語リストに `TMAX → tmux` の形で1行に1つ書くと、正しい表記に直る。

## APIキーとデータの扱い

- **キーの保存場所**: 端末の中だけ。Android Keystoreの鍵で暗号化して保存し、端末のバックアップと機種変更の転送には含めない。機種を変えたら、キーを入れ直す。
- **データの送り先**: 整形する文、プロンプト、用語リストを [OpenRouter](https://openrouter.ai/docs/guides/privacy/data-collection) に送る。OpenRouterは、選んだモデルの提供元（既定のモデルならGoogle）にそれを渡す。Spokenの作者には何も送られない。
- **学習や保存に使わせたくないとき**: 提供元の扱いは、OpenRouterの[プライバシー設定](https://openrouter.ai/settings/privacy)で選ぶ。Spokenの側では制限をかけていない。パスワードなど、外に出せない文には使わない。

### 端末をなくしたとき

1. 別の端末かPCで [APIキーのページ](https://openrouter.ai/keys) を開き、Spoken用のキーを削除する。その時点から、そのキーは使えなくなる。
2. [利用の記録](https://openrouter.ai/logs) で、覚えのない利用がないか確かめる。
3. 新しいキーを作り、新しい端末のSpokenに入れる。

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
