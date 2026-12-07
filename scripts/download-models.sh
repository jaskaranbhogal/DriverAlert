#!/usr/bin/env bash
set -euo pipefail

root=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)
if [[ $# -gt 1 ]]; then
    echo "Usage: download-models.sh [destination-directory]" >&2
    exit 2
fi
models=${1:-"$root/models"}
mkdir -p -- "$models"

if command -v sha256sum >/dev/null 2>&1; then
    sha_command=(sha256sum)
elif command -v shasum >/dev/null 2>&1; then
    sha_command=(shasum -a 256)
else
    echo "Install sha256sum or shasum to verify the models." >&2
    exit 1
fi

temporary_file=
trap 'if [[ -n "$temporary_file" ]]; then rm -f -- "$temporary_file"; fi' EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

valid_model() {
    local path=$1 expected=$2 digest
    [[ -f "$path" ]] || return 1
    digest=$("${sha_command[@]}" < "$path") || return 1
    [[ ${digest%% *} == "$expected" ]]
}

download_model() {
    local name=$1 url=$2 digest=$3 destination
    destination="$models/$name"
    if valid_model "$destination" "$digest"; then
        echo "$name is already verified."
        return
    fi

    if [[ -d "$destination" ]]; then
        echo "Cannot install $name because its destination is a directory: $destination" >&2
        return 1
    fi

    temporary_file=$(mktemp "$models/.$name.XXXXXXXX")
    echo "Downloading $name..."
    curl --fail --location --silent --show-error --retry 3 --connect-timeout 15 \
        --proto '=https' --proto-redir '=https' --output "$temporary_file" "$url"
    if ! valid_model "$temporary_file" "$digest"; then
        echo "SHA-256 verification failed for $name. The downloaded file was discarded." >&2
        return 1
    fi
    mv -f -- "$temporary_file" "$destination"
    temporary_file=
    echo "Verified $name."
}

download_model haarcascade_frontalface_alt2.xml \
    https://raw.githubusercontent.com/opencv/opencv/31b0eeea0b44b370fd0712312df4214d4ae1b158/data/haarcascades/haarcascade_frontalface_alt2.xml \
    7b0c967d9abbdfbde025eb9c786947d151b6426040d07a8f9562ed8fd90724b4
download_model lbfmodel.yaml \
    https://raw.githubusercontent.com/kurnianggoro/GSOC2017/7523caa8539ef58c5f4132bf99b13c617fbb58df/data/lbfmodel.yaml \
    70dd8b1657c42d1595d6bd13d97d932877b3bed54a95d3c4733a0f740d1fd66b
download_model face_detection_yunet_2023mar.onnx \
    https://media.githubusercontent.com/media/opencv/opencv_zoo/f12e12798e8314f7c074a6656816c048dcc95b7a/models/face_detection_yunet/face_detection_yunet_2023mar.onnx \
    8f2383e4dd3cfbb4553ea8718107fc0423210dc964f9f4280604804ed2552fa4
download_model face_landmarks.onnx \
    https://huggingface.co/naklitechie/face-landmarks-onnx/resolve/575c33816c840c5b156398adb485e4f8d138adc2/face_landmarks.onnx \
    f38c3321ceffbc9e95103480ad38cc3f52e7e1bde2bcee7cd9355d0b9138ac0c
download_model yolox_nano.onnx \
    https://github.com/Megvii-BaseDetection/YOLOX/releases/download/0.1.1rc0/yolox_nano.onnx \
    c789161ed43c8269fcd4e67c67eeeb4e80c622da2eb296a20bc6007bd18a0b7d
