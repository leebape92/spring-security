// 모든 화면 공통 스크립트 (layout.html 의 scripts 조각에서 불러옴)

// 뒤로·앞으로 가기 캐시에서 꺼낸 화면이면 서버에서 다시 받아 옴
// jQuery 이벤트는 브라우저 이벤트를 감싸므로 persisted 는 originalEvent 에서 꺼낸다
$(window).on('pageshow', function (event) {
    if (event.originalEvent.persisted) {
        location.reload();
    }
});

// 세션 남은 시간 표시 (페이지를 받은 시점부터 1초씩 감소)
$(function () {
    var $timer = $('.session-timer');
    if ($timer.length === 0) {
        return;                                   // 로그인 안 한 화면에는 표시 안 함
    }

    var remaining = parseInt($timer.data('seconds'), 10);
    var $value = $timer.find('.session-timer__value');

    function render() {
        var minutes = Math.floor(remaining / 60);
        var seconds = remaining % 60;
        $value.text(minutes + ':' + String(seconds).padStart(2, '0'));   // 예: 0:59
    }

    render();
    var intervalId = setInterval(function () {
        remaining--;
        if (remaining <= 0) {
            clearInterval(intervalId);
            $value.text('만료됨');
            return;
        }
        render();
    }, 1000);
});