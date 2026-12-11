// 업그레이드 안내 팝업(fragments/upgrade :: sheet) 채우기.
//
// 여닫기는 공용 바텀시트(/js/bottom-sheet.js)가 맡는다. AI 기능 스크립트가 429(AI_LIMIT_EXCEEDED)를 받으면
// window.UpgradeSheet.show(body) 를 부른다 — 본문의 used·limit 으로 "이번 달 n/n회 사용"을 채우고 연다.
// 팝업을 못 쓰는 환경이면 show() 가 false 를 돌려주고, 호출부는 /plan 으로 안내하면 된다.
(function () {
    var dialog = document.querySelector('dialog.upgrade-sheet');
    var sheet = dialog && window.BottomSheet ? window.BottomSheet.attach(dialog) : null;

    function setText(selector, value) {
        var el = dialog.querySelector(selector);
        if (el) el.textContent = value == null ? '' : String(value);
    }

    window.UpgradeSheet = {
        show: function (body) {
            if (!sheet) return false;
            setText('.upgrade-sheet-used', body && body.used);
            setText('.upgrade-sheet-limit', body && body.limit);
            sheet.open();
            return true;
        }
    };
})();
