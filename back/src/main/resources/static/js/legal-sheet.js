// 약관 팝업(fragments/legal :: sheet) 동작.
//
// a[data-legal-sheet] 를 누르면 페이지를 떠나지 않고 그 주소(/terms, /privacy)의 본문(.legal-page)을
// 가져와 바텀시트로 띄운다. 폰 뒤로가기로도 팝업만 닫히도록, 열 때 history 에 한 칸을 쌓고
// (같은 URL, state.legalSheet) 닫을 때는 그 칸을 되돌린다 — 그래서 어떤 방법으로 닫든 history 길이가
// 열기 전과 같고, 그다음 뒤로가기는 원래대로 이전 화면으로 간다.
(function () {
    var dialog = document.querySelector('dialog.legal-sheet');
    if (!dialog || typeof dialog.showModal !== 'function') {
        return; // 팝업을 못 쓰는 환경이면 링크가 원래대로 단독 페이지로 이동한다.
    }
    var titleEl = dialog.querySelector('.legal-sheet-title');
    var bodyEl = dialog.querySelector('.legal-sheet-body');
    var closeBtn = dialog.querySelector('.legal-sheet-close');
    var cache = {};
    var currentHref = null;

    function isSheetState(state) {
        return !!(state && state.legalSheet);
    }

    // 팝업이 열린 채로 새로고침되면 쌓아 둔 칸의 표시만 남는다 — 그 칸을 평범한 칸으로 되돌려 둔다.
    if (isSheetState(history.state)) {
        history.replaceState(null, '', location.href);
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

    function open(href) {
        if (!dialog.open) {
            history.pushState({ legalSheet: true }, '', location.href);
            document.documentElement.classList.add('legal-sheet-locked');
            dialog.showModal();
        }
        show(href);
    }

    function closeNow() {
        currentHref = null;
        if (dialog.open) dialog.close();
        document.documentElement.classList.remove('legal-sheet-locked');
    }

    // X·바깥 클릭·Esc: 열 때 쌓은 칸을 되돌린다 → popstate 에서 실제로 닫힌다.
    function requestClose() {
        if (isSheetState(history.state)) {
            history.back();
        } else {
            closeNow();
        }
    }

    // 폰 뒤로가기(그리고 requestClose 의 history.back)는 여기로 온다.
    window.addEventListener('popstate', function () {
        if (dialog.open && !isSheetState(history.state)) {
            closeNow();
        }
    });

    document.addEventListener('click', function (event) {
        if (event.defaultPrevented || event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) {
            return;
        }
        var link = event.target.closest && event.target.closest('a[data-legal-sheet]');
        if (!link) return;
        event.preventDefault();
        open(link.getAttribute('href'));
    });

    // 팝업 안의 "개인정보처리방침 보기" 같은 문서 간 링크는 팝업 안에서 바꿔 보여준다(칸을 더 쌓지 않음).
    bodyEl.addEventListener('click', function (event) {
        var link = event.target.closest && event.target.closest('a[href="/terms"], a[href="/privacy"]');
        if (!link) return;
        event.preventDefault();
        show(link.getAttribute('href'));
    });

    closeBtn.addEventListener('click', requestClose);

    dialog.addEventListener('cancel', function (event) {
        event.preventDefault();
        requestClose();
    });

    // ::backdrop 을 누르면 이벤트 대상이 dialog 자신이고 좌표가 시트 영역 밖이다.
    dialog.addEventListener('click', function (event) {
        if (event.target !== dialog) return;
        var r = dialog.getBoundingClientRect();
        var inside = event.clientX >= r.left && event.clientX <= r.right && event.clientY >= r.top && event.clientY <= r.bottom;
        if (!inside) requestClose();
    });
})();
