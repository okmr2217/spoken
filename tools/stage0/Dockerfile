# 段階0の音声変換用。ビルド: docker build -t spoken-ffmpeg tools/stage0
FROM alpine:3.22
RUN apk add --no-cache ffmpeg
ENTRYPOINT ["ffmpeg"]
