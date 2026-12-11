// 상품 사진을 브라우저에서 줄이는 공용 함수. 상품 저장(긴 변 1600px)과 AI 상품명 추천(1024px)이 함께 쓴다.
// 흰 배경을 먼저 칠해 투명 PNG가 JPEG로 바뀔 때 검게 변하지 않게 하고, 사진 방향(EXIF)은 브라우저가
// <img>를 그릴 때 반영한 결과를 그대로 쓴다.
(function () {
    function loadImage(file) {
        return new Promise(function (resolve, reject) {
            var img = new Image();
            var url = URL.createObjectURL(file);
            img.onload = function () {
                URL.revokeObjectURL(url);
                resolve(img);
            };
            img.onerror = function () {
                URL.revokeObjectURL(url);
                reject(new Error('image load failed'));
            };
            img.src = url;
        });
    }

    function drawJpeg(img, maxDimension, quality) {
        return new Promise(function (resolve, reject) {
            var scale = Math.min(1, maxDimension / Math.max(img.naturalWidth, img.naturalHeight));
            var canvas = document.createElement('canvas');
            canvas.width = Math.max(1, Math.round(img.naturalWidth * scale));
            canvas.height = Math.max(1, Math.round(img.naturalHeight * scale));
            var context = canvas.getContext('2d');
            context.fillStyle = '#ffffff';
            context.fillRect(0, 0, canvas.width, canvas.height);
            context.drawImage(img, 0, 0, canvas.width, canvas.height);
            canvas.toBlob(function (blob) {
                if (blob) {
                    resolve(blob);
                } else {
                    reject(new Error('resize failed'));
                }
            }, 'image/jpeg', quality);
        });
    }

    function jpegName(originalName) {
        var base = (originalName || 'photo').replace(/\.[^./]*$/, '') || 'photo';
        return base + '.jpg';
    }

    window.ImageResize = {
        // 긴 변이 maxDimension 이하인 JPEG Blob. 작은 사진도 다시 그린다(AI 전송용).
        toJpeg: function (file, maxDimension, quality) {
            return loadImage(file).then(function (img) {
                return drawJpeg(img, maxDimension, quality);
            });
        },

        // 긴 변이 maxDimension 보다 클 때만 줄인 JPEG File. 줄일 필요가 없거나, 실패하거나, timeoutMs 안에
        // 끝나지 않으면(메모리가 적은 폰에서 콜백이 오지 않는 경우) null — 원본을 그대로 쓴다.
        shrinkIfLarger: function (file, maxDimension, quality, timeoutMs) {
            var timeout = new Promise(function (resolve) {
                setTimeout(function () { resolve(null); }, timeoutMs);
            });
            var shrink = loadImage(file).then(function (img) {
                if (Math.max(img.naturalWidth, img.naturalHeight) <= maxDimension) {
                    return null;
                }
                return drawJpeg(img, maxDimension, quality).then(function (blob) {
                    return new File([blob], jpegName(file.name), {type: 'image/jpeg', lastModified: Date.now()});
                });
            }).catch(function () {
                return null;
            });
            return Promise.race([shrink, timeout]);
        }
    };
})();
