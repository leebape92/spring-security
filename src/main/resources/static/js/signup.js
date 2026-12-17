// 회원가입 폼: JSON 으로 POST /user/signup 호출 후 결과에 따라 오류 표시 / 로그인 화면 이동
$(function () {
    var $form = $('#signup-form');
    var $formError = $('#form-error');
    var $button = $form.find('button[type="submit"]');
    var fields = ['username', 'password', 'passwordConfirm'];

    function setFieldError(name, message) {
        $('#' + name + '-error').text(message || '');
        if (message) {
            $('#' + name).attr('aria-invalid', 'true');
        } else {
            $('#' + name).removeAttr('aria-invalid');
        }
    }

    function clearErrors() {
        $.each(fields, function (i, name) { setFieldError(name, ''); });
        $formError.text('').prop('hidden', true);
    }

    function showFormError(message) {
        $formError.text(message).prop('hidden', false);
    }

    // 서버(SignupRequest)와 같은 규칙으로 먼저 검사 - 최종 검증은 항상 서버에서 한다
    function validate(data) {
        var errors = {};
        if (!data.username) errors.username = '아이디를 입력하세요.';
        else if (!/^[a-zA-Z0-9_]{4,20}$/.test(data.username)) errors.username = '아이디는 영문, 숫자, _ 조합 4~20자입니다.';

        if (!data.password) errors.password = '비밀번호를 입력하세요.';
        else if (data.password.length < 8 || data.password.length > 64) errors.password = '비밀번호는 8~64자입니다.';

        if (!data.passwordConfirm) errors.passwordConfirm = '비밀번호 확인을 입력하세요.';
        else if (data.password !== data.passwordConfirm) errors.passwordConfirm = '비밀번호가 서로 다릅니다.';
        return errors;
    }

    function showErrors(errors) {
        var first = null;
        $.each(fields, function (i, name) {
            if (errors[name]) {
                setFieldError(name, errors[name]);
                if (!first) first = name;
            }
        });
        if (first) $('#' + first).trigger('focus');
    }

    $form.on('submit', function (event) {
        event.preventDefault();
        clearErrors();

        var data = {
            username: $.trim($('#username').val()),
            password: $('#password').val(),
            passwordConfirm: $('#passwordConfirm').val()
        };

        var errors = validate(data);
        if (!$.isEmptyObject(errors)) {
            showErrors(errors);
            return;
        }

        $button.prop('disabled', true).text('가입하는 중…');

        $.ajax({
            url: $form.attr('action'),
            type: 'POST',
            contentType: 'application/json',
            data: JSON.stringify(data),
            // JSON 이 아닌 응답(예: 세션 만료로 시큐리티가 로그인 화면 HTML 로 redirect)은 error 로 처리된다
            dataType: 'json'
        })
        .done(function (body, textStatus, xhr) {
            if (xhr.status === 201) {
                window.location.href = '/loginSecurity?signup=true';
            } else {
                showFormError('가입하지 못했습니다. 잠시 후 다시 시도하세요.');
            }
        })
        .fail(function (xhr) {
            if (xhr.status === 0) {
                showFormError('서버에 연결하지 못했습니다. 네트워크를 확인하세요.');
                return;
            }
            var body = xhr.responseJSON; // 400(검증 실패), 409(아이디 중복) 응답 본문
            if (body && body.fieldErrors && !$.isEmptyObject(body.fieldErrors)) {
                showErrors(body.fieldErrors);
            } else {
                showFormError((body && body.message) || '가입하지 못했습니다. 잠시 후 다시 시도하세요.');
            }
        })
        .always(function () {
            $button.prop('disabled', false).text('가입하기');
        });
    });
});
