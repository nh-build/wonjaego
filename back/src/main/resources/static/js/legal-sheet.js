// 법적 문서 팝업(fragments/legal :: sheet) 내용 채우기.
//
// 여닫기는 공용 바텀시트(/js/bottom-sheet.js)가 맡는다. 여기서는 a[data-legal-sheet] 를 누르면 그 주소
// (/terms, /privacy)의 본문(.legal-page)을 가져와 시트에 채워 보여 주고, 시트 안의 문서 간 링크는
// 시트 안에서 바꿔 보여 준다(history 칸을 더 쌓지 않음).
(function () {
    var dialog = document.querySelector('dialog.legal-sheet');
    if (!dialog || !window.BottomSheet) {
        return;
    }
    var titleEl = dialog.querySelector('.legal-sheet-title');
    var bodyEl = dialog.querySelector('.legal-sheet-body');
    var cache = {};
    var currentHref = null;

    var sheet = window.BottomSheet.attach(dialog, {
        onClose: function () { currentHref = null; }
    });
    if (!sheet) {
        return; // 팝업을 못 쓰는 환경이면 링크가 원래대로 단독 페이지로 이동한다.
    }

    function setStatus(text) {
        bodyEl.innerHTML = '';
        var p = document.createElement('p');
        p.className = 'legal-sheet-status';
        p.textContent = text;
        bodyEl.appendChild(p);
    }

    function load(href) {
        if (!cache[href]) {
            cache[href] = fetch(href, { credentials: 'same-origin', headers: { Accept: 'text/html' } })
                .then(function (res) {
                    if (!res.ok) throw new Error('HTTP ' + res.status);
                    return res.text();
                })
                .then(function (html) {
                    var doc = new DOMParser().parseFromString(html, 'text/html');
                    var page = doc.querySelector('.legal-page');
                    if (!page) throw new Error('본문 없음');
                    var title = doc.querySelector('.legal-topbar-title');
                    return { title: title ? title.textContent.trim() : '', page: page };
                })
                .catch(function (err) {
                    delete cache[href];
                    throw err;
                });
        }
        return cache[href];
    }

    function show(href) {
        currentHref = href;
        titleEl.textContent = '';
        setStatus('불러오는 중…');
        load(href).then(function (result) {
            if (currentHref !== href) return;
            titleEl.textContent = result.title;
            bodyEl.innerHTML = '';
            bodyEl.appendChild(document.importNode(result.page, true));
            bodyEl.scrollTop = 0;
        }).catch(function () {
            if (currentHref !== href) return;
            setStatus('문서를 불러오지 못했습니다. 잠시 후 다시 시도해주세요.');
        });
    }

    document.addEventListener('click', function (event) {
        if (event.defaultPrevented || event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) {
            return;
        }
        var link = event.target.closest && event.target.closest('a[data-legal-sheet]');
        if (!link) return;
        event.preventDefault();
        sheet.open();
        show(link.getAttribute('href'));
    });

    bodyEl.addEventListener('click', function (event) {
        var link = event.target.closest && event.target.closest('a[href="/terms"], a[href="/privacy"]');
        if (!link) return;
        event.preventDefault();
        show(link.getAttribute('href'));
    });
})();
