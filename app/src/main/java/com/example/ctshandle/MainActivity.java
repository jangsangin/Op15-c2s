package com.example.ctshandle;

import android.app.Activity;
import android.os.Bundle;
import android.view.WindowInsets;
import android.widget.ScrollView;
import android.widget.TextView;

/** Static help page. The module itself has no settings; everything happens in the hooks. */
public class MainActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        float d = getResources().getDisplayMetrics().density;
        int pad = (int) (20 * d);

        TextView text = new TextView(this);
        text.setTextSize(15f);
        text.setLineSpacing(0f, 1.25f);
        text.setText(
                "핸들 길게 누르기 → 서클투서치\n\n"
                + "제스처바(핸들)를 길게 누르면 서클투서치만 실행합니다. "
                + "제미나이(기본 어시스턴트)와 OEM 화면 식별은 같이 실행되지 않습니다.\n\n"
                + "[사용 방법]\n"
                + "1. LSPosed에서 이 모듈을 켜고 범위를 3개 모두 선택\n"
                + "   · 시스템 프레임워크 (system)\n"
                + "   · 시스템 UI (com.android.systemui)\n"
                + "   · Google (com.google.android.googlequicksearchbox)\n"
                + "2. 재부팅\n"
                + "3. 기존 ColorOS-Assistant(AssistRestore) 모듈은 끄세요. 같은 제스처를 "
                + "동시에 가로채면 먼저 잡은 쪽만 동작합니다.\n\n"
                + "[로그 확인]\n"
                + "LSPosed 로그에서 태그 CtsHandle 을 보세요.\n"
                + "· circle_to_search_triggered : 정상 실행\n"
                + "· assist_swallowed : 제미나이 호출을 막음\n"
                + "· cts_skipped reason=debounce : 한 번의 길게 누르기를 중복 호출하지 않음\n"
                + "· cts_skipped reason=nav_bar_switch_off : 설정에서 핸들 길게 누르기가 꺼져 있음\n"
                + "· hook_failed / hook_candidate_missing : 펌웨어 업데이트로 훅 대상이 바뀜");

        ScrollView root = new ScrollView(this);
        root.setPadding(pad, pad, pad, pad);
        root.addView(text);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars());
            v.setPadding(pad + bars.left, pad + bars.top, pad + bars.right, pad + bars.bottom);
            return WindowInsets.CONSUMED;
        });
        setContentView(root);
    }
}
