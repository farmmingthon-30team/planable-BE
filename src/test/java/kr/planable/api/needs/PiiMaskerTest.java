package kr.planable.api.needs;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PiiMaskerTest {

    private final PiiMasker masker = new PiiMasker();

    @Test
    void 휴대전화번호를_가린다() {
        var result = masker.mask(
                "연락처는 010-0000-0000이고 운동하고 싶어요"
        );

        assertThat(result.text())
                .isEqualTo("연락처는 [연락처]이고 운동하고 싶어요");

        assertThat(result.removedKinds())
                .containsExactly("연락처");
    }

    @Test
    void 하이픈이_없는_휴대전화번호도_가린다() {
        var result = masker.mask("01000000000 연락 주세요");

        assertThat(result.text())
                .isEqualTo("[연락처] 연락 주세요");

        assertThat(result.removedKinds())
                .containsExactly("연락처");
    }

    @Test
    void 일반전화번호를_가린다() {
        var result = masker.mask("전화번호는 02-0000-0000입니다");

        assertThat(result.text())
                .isEqualTo("전화번호는 [연락처]입니다");

        assertThat(result.removedKinds())
                .containsExactly("연락처");
    }

    @Test
    void 주민등록번호_형식을_가린다() {
        var result = masker.mask("000000-1000000 상담받고 싶어요");

        assertThat(result.text())
                .isEqualTo("[주민번호] 상담받고 싶어요");

        assertThat(result.removedKinds())
                .containsExactly("주민번호");
    }

    @Test
    void 이메일을_가린다() {
        var result = masker.mask("test@example.com으로 보내주세요");

        assertThat(result.text())
                .isEqualTo("[이메일]으로 보내주세요");

        assertThat(result.removedKinds())
                .containsExactly("이메일");
    }

    @Test
    void 생년월일을_가린다() {
        var result = masker.mask("2000년 1월 1일생이에요");

        assertThat(result.text())
                .isEqualTo("[생년월일]생이에요");

        assertThat(result.removedKinds())
                .containsExactly("생년월일");
    }

    @Test
    void 날짜를_계좌번호로_중복처리하지_않는다() {
        var result = masker.mask("2026-12-19 상담받았어요");

        assertThat(result.text())
                .isEqualTo("[생년월일] 상담받았어요");

        assertThat(result.removedKinds())
                .containsExactly("생년월일");
    }

    @Test
    void 상세주소와_번지를_가린다() {
        var result = masker.mask("123번지 101동 202호에 살아요");

        assertThat(result.text())
                .isEqualTo("[주소] [주소]에 살아요");

        assertThat(result.removedKinds())
                .containsExactly("주소");
    }

    @Test
    void 계좌번호_형식을_가린다() {
        var result = masker.mask("계좌는 123-456-789012입니다");

        assertThat(result.text())
                .isEqualTo("계좌는 [계좌번호]입니다");

        assertThat(result.removedKinds())
                .containsExactly("계좌번호");
    }

    @Test
    void 같은_종류는_한번만_기록한다() {
        var result = masker.mask(
                "010-0000-0000 또는 010-1111-1111"
        );

        assertThat(result.text())
                .isEqualTo("[연락처] 또는 [연락처]");

        assertThat(result.removedKinds())
                .containsExactly("연락처");
    }

    @Test
    void 여러_개인정보를_한번에_가린다() {
        var result = masker.mask(
                "010-0000-0000 test@example.com 101동 202호"
        );

        assertThat(result.text())
                .isEqualTo("[연락처] [이메일] [주소]");

        assertThat(result.removedKinds())
                .containsExactly("연락처", "이메일", "주소");
    }

    @Test
    void 개인정보가_없으면_원래_문장을_유지한다() {
        String text = "운동도 하고 직업훈련도 받고 싶어요";

        var result = masker.mask(text);

        assertThat(result.text()).isEqualTo(text);
        assertThat(result.removedKinds()).isEmpty();
    }

    @Test
    void 빈_문장을_처리한다() {
        var result = masker.mask("   ");

        assertThat(result.text()).isEmpty();
        assertThat(result.removedKinds()).isEmpty();
    }

    @Test
    void null을_처리한다() {
        var result = masker.mask(null);

        assertThat(result.text()).isEmpty();
        assertThat(result.removedKinds()).isEmpty();
    }
}