// 공용 바텀시트(fragments/sheet :: assets). 법적 문서 팝업·업그레이드 안내 팝업이 함께 쓴다.
//
// 현재 화면 위에 <dialog class="bottom-sheet"> 를 띄우고, 폰 뒤로가기로도 팝업만 닫히도록 열 때
// history 에 한 칸(같은 URL, state.bottomSheet = 시트 id)을 쌓는다. X·바깥 클릭·Esc 는 그 칸을
// 되돌리고(history.back), 실제로 닫는 일은 popstate 에서 한다 — 그래서 어떤 방법으로 닫든 history
// 길이가 열기 전과 같고, 그다음 뒤로가기는 원래대로 이전 화면으로 간다.
//
// 규칙:
// - 한 번에 시트 하나만 열린다. 다른 시트가 열려 있을 때 새 시트를 열면 그 시트를 닫고 같은 history 칸을
//   이어받는다(칸이 둘 쌓이지 않는다).
// - 닫힘 정리(스크롤 잠금 해제, 쌓은 칸 되돌리기, onClose)는 dialog 의 close 이벤트 한 곳에서 한다 —
//   그래서 시트 안에서 dialog.close() 나 <form method="dialog"> 로 닫아도 상태가 어긋나지 않는다.
// - 닫은 뒤 앞으로가기로 시트의 칸에 다시 들어오면 그 칸을 바로 되돌린다(헛도는 뒤로가기 방지).
//
// 사용: var sheet = BottomSheet.attach(dialogEl, { onClose: fn });  sheet.open();  sheet.requestClose();
// 시트 안의 .bottom-sheet-close 버튼은 자동으로 닫기 요청에 연결된다.
(function () {
    if (window.BottomSheet) {
        return; // 한 페이지에 시트 조각이 여러 번 들어와도 한 번만 정의한다.
    }

    var LOCK_CLASS = 'bottom-sheet-locked';
    var nextId = 1;
    var active = null; // 지금 열린 시트의 내부 상태 { id, dialog, handingOver }

    function sheetIdOf(state) {
        return state && state.bottomSheet ? state.bottomSheet : null;
    }

    // 시트가 열린 채로 새로고침되면 쌓아 둔 칸의 표시만 남는다 — 평범한 칸으로 되돌려 둔다.
    // (legalSheet 는 공용 모듈 이전 버전이 쓰던 표시.)
    if (history.state && (history.state.bottomSheet || history.state.legalSheet)) {
        history.replaceState(null, '', location.href);
    }

    function attach(dialog, options) {
        if (!dialog || typeof dialog.showModal !== 'function') {
            return null; // <dialog> 를 못 쓰는 환경 — 호출부는 원래 링크 동작으로 둔다.
        }
        if (dialog.bottomSheetController) {
            return dialog.bottomSheetController; // 같은 dialog 에 두 번 붙여도 리스너를 겹쳐 달지 않는다.
        }
        var self = { id: 'sheet-' + nextId++, dialog: dialog, handingOver: false };
        var onClose = (options && options.onClose) || function () {};

        function open() {
            if (dialog.open) return;
            if (active) {
                // 열린 시트의 칸을 이어받는다: 그 시트는 칸을 되돌리지 않고 닫히고, 칸의 주인만 바뀐다.
                active.handingOver = true;
                active.dialog.close();
                history.replaceState({ bottomSheet: self.id }, '', location.href);
            } else {
                history.pushState({ bottomSheet: self.id }, '', location.href);
            }
            active = self;
            document.documentElement.classList.add(LOCK_CLASS);
            dialog.showModal();
        }

        function requestClose() {
            if (!dialog.open) return;
            if (sheetIdOf(history.state) === self.id) {
                history.back(); // → popstate → dialog.close() → close 이벤트에서 정리
            } else {
                dialog.close();
            }
        }

        dialog.addEventListener('close', function () {
            if (active === self) {
                active = null;
                document.documentElement.classList.remove(LOCK_CLASS);
            }
            var handingOver = self.handingOver;
            self.handingOver = false;
            // 칸을 되돌리지 않은 채 닫혔다면(dialog.close() 직접 호출 등) 여기서 되돌린다.
            if (!handingOver && sheetIdOf(history.state) === self.id) {
                history.back();
            }
            onClose();
        });

        window.addEventListener('popstate', function () {
            var stateId = sheetIdOf(history.state);
            if (dialog.open && stateId !== self.id) {
                dialog.close(); // 폰 뒤로가기(또는 requestClose 의 history.back)
            } else if (!dialog.open && stateId === self.id) {
                history.back(); // 닫힌 뒤 앞으로가기로 이 시트의 칸에 다시 들어옴
            }
        });

        dialog.addEventListener('cancel', function (event) {
            event.preventDefault();
            requestClose();
        });

        // ::backdrop 을 누르면 이벤트 대상이 dialog 자신이고 좌표가 시트 영역 밖이다.
        dialog.addEventListener('click', function (event) {
            if (event.target !== dialog) return;
            var r = dialog.getBoundingClientRect();
            var inside = event.clientX >= r.left && event.clientX <= r.right
                && event.clientY >= r.top && event.clientY <= r.bottom;
            if (!inside) requestClose();
        });

        Array.prototype.forEach.call(dialog.querySelectorAll('.bottom-sheet-close'), function (button) {
            button.addEventListener('click', requestClose);
        });

        dialog.bottomSheetController = { open: open, requestClose: requestClose };
        return dialog.bottomSheetController;
    }

    window.BottomSheet = { attach: attach };
})();
