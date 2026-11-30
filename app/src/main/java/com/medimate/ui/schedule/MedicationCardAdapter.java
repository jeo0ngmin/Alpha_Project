package com.medimate.ui.schedule;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.medimate.R;
import com.medimate.medication.DoseItem;
import com.medimate.medication.SyncState;
import com.medimate.ui.LargeText;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * [JE 디자인] 복약알림의 약 카드 목록.
 * 카드 하나가 약 하나이고, 그날의 복용 시간이 버튼으로 나란히 놓인다.
 * 시간 버튼을 누르면 복용 완료로 기록하고(채워진 버튼), 다시 누르면 취소를 묻는다. ">"는 일정 수정·삭제.
 */
public class MedicationCardAdapter extends RecyclerView.Adapter<MedicationCardAdapter.Holder> {

    /** 한 줄에 놓는 시간 버튼 수 (JE 디자인) */
    private static final int COLUMNS = 3;
    /** 글씨를 크게 해 둔 기기에서는 "오전 08:00"이 버튼에 꽉 차서 한 줄에 2개만 놓는다 */
    private static final int COLUMNS_LARGE_TEXT = 2;

    private final Consumer<DoseItem> onDose;
    private final Consumer<DoseItem> onMore;
    private List<MedicationGroups.Group> groups = new ArrayList<>();
    private boolean notificationsBlocked;

    public MedicationCardAdapter(Consumer<DoseItem> onDose, Consumer<DoseItem> onMore) {
        this.onDose = onDose;
        this.onMore = onMore;
    }

    public void submitList(List<DoseItem> doses) {
        groups = MedicationGroups.of(doses);
        // 하루치 약 몇 개뿐이라 통째로 다시 그린다
        notifyDataSetChanged();
    }

    /** 알림 권한이 꺼져 있으면 버튼 설명에 "알림 꺼짐"을 붙인다 */
    public void setNotificationsBlocked(boolean blocked) {
        if (notificationsBlocked != blocked) {
            notificationsBlocked = blocked;
            notifyDataSetChanged();
        }
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_medication_card, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        holder.bind(groups.get(position), notificationsBlocked, onDose, onMore);
    }

    @Override
    public int getItemCount() {
        return groups.size();
    }

    static class Holder extends RecyclerView.ViewHolder {
        private final TextView name;
        private final TextView dosage;
        private final View more;
        private final LinearLayout times;

        Holder(View view) {
            super(view);
            name = view.findViewById(R.id.text_card_name);
            dosage = view.findViewById(R.id.text_card_dosage);
            more = view.findViewById(R.id.button_card_more);
            times = view.findViewById(R.id.container_times);
        }

        void bind(MedicationGroups.Group group, boolean notificationsBlocked,
                  Consumer<DoseItem> onDose, Consumer<DoseItem> onMore) {
            Context context = itemView.getContext();
            name.setText(group.drugName);
            dosage.setText(context.getString(R.string.schedule_dose_amount, group.dosage));
            more.setContentDescription(context.getString(R.string.schedule_card_more_desc, group.drugName));
            more.setOnClickListener(v -> onMore.accept(group.doses.get(0)));

            int columns = LargeText.isLarge(context) ? COLUMNS_LARGE_TEXT : COLUMNS;
            times.removeAllViews();
            LayoutInflater inflater = LayoutInflater.from(context);
            LinearLayout row = null;
            for (int i = 0; i < group.doses.size(); i++) {
                if (i % columns == 0) {
                    row = new LinearLayout(context);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    times.addView(row, new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
                }
                DoseItem dose = group.doses.get(i);
                MaterialButton button = (MaterialButton) inflater.inflate(R.layout.item_dose_time_button, row, false);
                style(button, dose, notificationsBlocked);
                button.setOnClickListener(v -> onDose.accept(dose));
                row.addView(button);
            }
            // 마지막 줄이 다 차지 않으면 빈 칸으로 채워 버튼 너비를 맞춘다
            int rest = group.doses.size() % columns;
            for (int i = rest; row != null && rest != 0 && i < columns; i++) {
                View spacer = new View(context);
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, 0, 1f);
                params.setMarginEnd(Math.round(6 * context.getResources().getDisplayMetrics().density));
                row.addView(spacer, params);
            }
        }

        private static void style(MaterialButton button, DoseItem dose, boolean notificationsBlocked) {
            Context context = button.getContext();
            boolean taken = dose.status == DoseItem.Status.TAKEN;
            int sage = ContextCompat.getColor(context, R.color.medimate_sage);
            int sageDark = ContextCompat.getColor(context, R.color.medimate_sage_dark);
            button.setText(DoseText.clock(dose.time));
            // 복용 완료는 채운 버튼, 그 밖에는 테두리 버튼 (JE 디자인)
            button.setBackgroundTintList(ColorStateList.valueOf(taken
                    ? sage : ContextCompat.getColor(context, R.color.medimate_card)));
            button.setStrokeColor(ColorStateList.valueOf(taken ? sage : sageDark));
            button.setTextColor(taken ? ContextCompat.getColor(context, R.color.white) : sageDark);

            // 색만으로는 상태를 알 수 없는 사용자를 위해 상태·안내를 말로 붙인다
            String note = note(dose, notificationsBlocked);
            String action = context.getString(taken
                    ? R.string.schedule_dose_cancel_hint : R.string.schedule_dose_take_hint);
            button.setContentDescription(dose.drugName + ", " + DoseText.time(dose.time) + ", " + dose.status.label
                    + (note.isEmpty() ? "" : ", " + note) + ". " + action);
        }

        private static String note(DoseItem dose, boolean notificationsBlocked) {
            if (dose.syncState == SyncState.FAILED) {
                return "저장 실패";
            }
            if (dose.syncState == SyncState.PENDING) {
                return "동기화 대기";
            }
            if (dose.status == DoseItem.Status.SCHEDULED && (notificationsBlocked || !dose.remindersEnabled)) {
                return "알림 꺼짐";
            }
            return "";
        }
    }
}
