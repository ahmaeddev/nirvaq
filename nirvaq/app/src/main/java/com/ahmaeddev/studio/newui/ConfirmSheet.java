package com.ahmaeddev.studio.newui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;

import androidx.fragment.app.FragmentActivity;

import com.ahmaeddev.studio.R;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

/**
 * The confirm sheet (mockup {@code form(title, sub, '', okLabel, fn)} with no body).
 *
 * <p>Title, subtitle, Cancel and one confirming button - no input field, so the confirming
 * button is never disabled. Cancel only closes; the confirming button closes and then runs the
 * callback, which is {@code b.onclick = function(){fn(); close()}} with the close deferred.</p>
 *
 * <p>Used for "Remove project?" with {@code <name> will be removed from this list.} and the
 * buttons Cancel / Remove.</p>
 */
public class ConfirmSheet extends BottomSheetDialogFragment {

    public interface OnConfirm {
        void onConfirm();
    }

    public static final String TAG = "nirvaq-confirm";

    private static final String ARG_TITLE = "title";
    private static final String ARG_SUB = "sub";
    private static final String ARG_OK = "ok";

    /**
     * Held on the instance rather than in arguments: the sheet is only ever created in code and
     * shown immediately, so it survives configuration changes through the fragment itself.
     */
    private OnConfirm callback;

    /** Builds and shows the sheet in one call. */
    public static void show(FragmentActivity activity,
                            String title,
                            String sub,
                            String okLabel,
                            OnConfirm callback) {
        ConfirmSheet sheet = new ConfirmSheet();
        sheet.callback = callback;
        Bundle args = new Bundle();
        args.putString(ARG_TITLE, title);
        args.putString(ARG_SUB, sub);
        args.putString(ARG_OK, okLabel);
        sheet.setArguments(args);
        sheet.show(activity.getSupportFragmentManager(), TAG);
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        return inflater.inflate(R.layout.sheet_confirm, container, false);
    }

    @Override
    public void onViewCreated(View view, Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        Bundle args = getArguments();

        TextView title = view.findViewById(R.id.tvConfirmTitle);
        if (title != null && args != null) title.setText(args.getString(ARG_TITLE, ""));

        TextView sub = view.findViewById(R.id.tvConfirmSub);
        if (sub != null) {
            String text = args == null ? null : args.getString(ARG_SUB);
            sub.setText(text == null ? "" : text);
            sub.setVisibility(text == null || text.isEmpty() ? View.GONE : View.VISIBLE);
        }

        Button cancel = view.findViewById(R.id.btnCancel);
        if (cancel != null) cancel.setOnClickListener(v -> dismiss());

        Button confirm = view.findViewById(R.id.btnRemove);
        if (confirm != null) {
            if (args != null) {
                String ok = args.getString(ARG_OK);
                if (ok != null && !ok.isEmpty()) confirm.setText(ok);
            }
            confirm.setOnClickListener(v -> {
                OnConfirm pending = callback;
                dismiss();
                if (pending != null) pending.onConfirm();
            });
        }
    }
}
