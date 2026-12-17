package com.ahmaeddev.studio.ai;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Typeface;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.ahmaeddev.studio.R;
import com.ahmaeddev.studio.core.UI;
import com.ahmaeddev.studio.core.Res;
import com.ahmaeddev.studio.core.Fonts;

/** Details behind the token box in the chat header. */
public final class UsageDialog {
    private UsageDialog() {}

    public static void show(final Activity a, Chat chat, String providerId, String modelId, int nextEstimate, long live) {
        ScrollView sv = new ScrollView(a);
        LinearLayout box = UI.vbox(a);
        box.setPaddingRelative(UI.dp(a, 20), UI.dp(a, 6), UI.dp(a, 20), UI.dp(a, 6));
        sv.addView(box);

        long in = chat == null ? 0 : chat.tokensIn, out = chat == null ? 0 : chat.tokensOut;
        section(a, box, Res.s(R.string.this_chat));
        row(a, box, Res.s(R.string.total), Ai.compact(in + out + live) + (live > 0 ? "  (writing…)" : ""), true);
        row(a, box, Res.s(R.string.sent_to_the_ai), Ai.compact(in), false);
        row(a, box, Res.s(R.string.written_by_the_ai), Ai.compact(out), false);
        Chat.Message last = null;
        if (chat != null) for (Chat.Message m : chat.messages) if (m.role.equals("assistant") && m.tokIn + m.tokOut > 0) last = m;
        if (last != null) row(a, box, Res.s(R.string.last_reply), Res.s(R.string.arg_1_in_arg_2_out, Ai.compact(last.tokIn), Ai.compact(last.tokOut)), false);
        row(a, box, Res.s(R.string.next_request_estimate), Res.s(R.string.arg_1_4, Ai.compact(nextEstimate)), false);

        section(a, box, Res.s(R.string.all_chats_on_this_phone));
        row(a, box, Res.s(R.string.requests), String.valueOf(Ai.requests(a)), false);
        row(a, box, Res.s(R.string.sent), Ai.compact(Ai.totalIn(a)), false);
        row(a, box, Res.s(R.string.written), Ai.compact(Ai.totalOut(a)), false);

        AiProvider p = Ai.providers(a).get(providerId);
        if (p != null) {
            section(a, box, Res.s(R.string.provider));
            row(a, box, p.name, modelId == null ? "" : modelId, false);
            int n = p.keyCount();
            if (n > 1) {
                long now = System.currentTimeMillis();
                int usable = p.usableKeyCount(now);
                int active = 0, i = 0;
                for (AiProvider.KeySlot k : p.keys) { i++; if (active == 0 && k.usable(now)) active = i; }
                row(a, box, Res.s(R.string.api_keys), Res.s(R.string.arg_1_arg_2_ready_arg_3, n, usable, (active > 0 ? ", using #" + active : "")), false);
            }
        }
        TextView note = UI.label(a, Res.s(R.string.numbers_come_from_the_provider_when_it_reports_them_otherwis), 11, true);
        note.setPaddingRelative(0, UI.dp(a, 12), 0, 0);
        box.addView(note);

        UI.dialog(a).setTitle(Res.s(R.string.token_usage)).setView(sv).setPositiveButton(Res.s(R.string.close), null)
                .setNeutralButton(Res.s(R.string.reset_totals), (d, w) -> { Ai.resetUsage(a); UI.toast(a, Res.s(R.string.all_chats_totals_reset)); }).show();
    }

    private static void section(Activity a, LinearLayout box, String t) {
        TextView s = UI.label(a, t.toUpperCase(), 10.5f, true);
        s.setLetterSpacing(0.08f);
        s.setPaddingRelative(0, UI.dp(a, 14), 0, UI.dp(a, 4));
        box.addView(s);
    }

    private static void row(Activity a, LinearLayout box, String k, String v, boolean big) {
        LinearLayout r = UI.hbox(a);
        r.setPaddingRelative(0, UI.dp(a, 5), 0, UI.dp(a, 5));
        TextView kk = UI.label(a, k, 13.5f, false);
        r.addView(kk, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView vv = UI.label(a, v, big ? 17 : 13.5f, false);
        vv.setTextColor(UI.color(a, big ? R.attr.bAccent : R.attr.bText));
        vv.setTypeface(Fonts.medium());
        r.addView(vv);
        box.addView(r);
    }
}
