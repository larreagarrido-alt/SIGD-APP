package pe.net.ws.kpiweb.features.common;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.EditText;

import androidx.annotation.DrawableRes;
import androidx.core.widget.ImageViewCompat;
import androidx.core.widget.NestedScrollView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import pe.net.ws.kpiweb.R;
import pe.net.ws.kpiweb.features.collaborator.common.CollaboratorProfilePhotoLoader;

/** Shared themed single/multiple selector. Changes are committed only on confirmation. */
public final class SigdSelectionSheet {
    public interface OnConfirm { void accept(Set<Integer> ids); }

    public static final class Option {
        public final int id;
        public final String title;
        public final String detail;
        @DrawableRes public final int icon;
        public final int accent;
        public final int workerId;

        public Option(int id, String title, String detail, @DrawableRes int icon, int accent, int workerId) {
            this.id=id; this.title=title; this.detail=detail; this.icon=icon; this.accent=accent; this.workerId=workerId;
        }
    }

    private SigdSelectionSheet() { }

    public static void show(Activity activity, String title, String subtitle, List<Option> options,
                            boolean multiple, Collection<Integer> selected, OnConfirm confirm) {
        showInternal(activity,title,subtitle,options,multiple,selected,confirm,false);
    }

    /** Displays status rows without suggesting that a pending KPI can be approved here. */
    public static void showInfo(Activity activity, String title, String subtitle, List<Option> options) {
        showInternal(activity,title,subtitle,options,false,java.util.Collections.emptySet(),ids->{},true);
    }

    private static void showInternal(Activity activity, String title, String subtitle, List<Option> options,
                                     boolean multiple, Collection<Integer> selected, OnConfirm confirm,
                                     boolean informational) {
        final int surface=activity.getColor(R.color.admin_bg_main);
        final int card=activity.getColor(R.color.admin_card_bg);
        final int selectedCard=activity.getColor(R.color.admin_surface_tertiary);
        final int border=activity.getColor(R.color.admin_border);
        final int primary=activity.getColor(R.color.admin_text_primary);
        final int secondary=activity.getColor(R.color.admin_text_secondary);
        final int purple=activity.getColor(R.color.admin_purple_primary);
        final LinkedHashSet<Integer> draft=new LinkedHashSet<>(selected);

        BottomSheetDialog dialog=new BottomSheetDialog(activity);
        LinearLayout root=new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(activity,18),dp(activity,12),dp(activity,18),dp(activity,18));
        root.setBackground(shape(surface,0,22,activity));

        View handle=new View(activity);
        handle.setBackground(shape(border,0,4,activity));
        LinearLayout.LayoutParams handleParams=new LinearLayout.LayoutParams(dp(activity,42),dp(activity,4));
        handleParams.gravity=Gravity.CENTER_HORIZONTAL;
        handleParams.bottomMargin=dp(activity,16);
        root.addView(handle,handleParams);

        LinearLayout header=new LinearLayout(activity);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout heading=new LinearLayout(activity);
        heading.setOrientation(LinearLayout.VERTICAL);
        TextView headingTitle=label(activity,title,19,true,primary);
        heading.addView(headingTitle);
        if (subtitle!=null && !subtitle.isEmpty()) {
            TextView caption=label(activity,subtitle,12,false,secondary);
            caption.setPadding(0,dp(activity,3),0,0);
            heading.addView(caption);
        }
        header.addView(heading,new LinearLayout.LayoutParams(0,-2,1));
        ImageView close=new ImageView(activity);
        close.setImageResource(R.drawable.admin_ic_close);
        ImageViewCompat.setImageTintList(close,ColorStateList.valueOf(secondary));
        close.setPadding(dp(activity,12),dp(activity,12),dp(activity,12),dp(activity,12));
        close.setContentDescription(informational?"Cerrar lista":"Cerrar selección");
        close.setOnClickListener(v->dialog.dismiss());
        header.addView(close,new LinearLayout.LayoutParams(dp(activity,44),dp(activity,44)));
        root.addView(header);

        TextView counter=label(activity,"",12,false,secondary);
        counter.setPadding(0,dp(activity,12),0,dp(activity,7));
        root.addView(counter);
        EditText search=new EditText(activity);
        search.setSingleLine(true);
        search.setTextSize(14);
        search.setTextColor(primary);
        search.setHintTextColor(secondary);
        search.setHint("Buscar por nombre o cargo");
        search.setPadding(dp(activity,14),0,dp(activity,14),0);
        search.setBackground(shape(card,border,14,activity));
        if (options.size()>8) {
            LinearLayout.LayoutParams searchParams=new LinearLayout.LayoutParams(-1,dp(activity,48));
            searchParams.topMargin=dp(activity,4);
            searchParams.bottomMargin=dp(activity,9);
            root.addView(search,searchParams);
        }

        NestedScrollView scroll=new NestedScrollView(activity);
        scroll.setFillViewport(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setNestedScrollingEnabled(true);
        LinearLayout rows=new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(rows);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,dp(activity,Math.min(440,Math.max(110,options.size()*76)))));

        Runnable[] render={null};
        render[0]=()->{
            rows.removeAllViews();
            String query=search.getText().toString().trim().toLowerCase(Locale.ROOT);
            int matches=0;
            for (Option option:options) {
                if (!(option.title+" "+option.detail).toLowerCase(Locale.ROOT).contains(query)) continue;
                matches++;
                if (matches>80) continue;
                boolean checked=draft.contains(option.id);
                LinearLayout row=new LinearLayout(activity);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(activity,12),dp(activity,11),dp(activity,12),dp(activity,11));
                row.setBackground(shape(checked?selectedCard:card,checked?purple:border,16,activity));
                row.setMinimumHeight(dp(activity,64));
                LinearLayout.LayoutParams rowParams=new LinearLayout.LayoutParams(-1,-2);
                rowParams.bottomMargin=dp(activity,8);
                rows.addView(row,rowParams);

                if (option.workerId>0) {
                    ImageView photo=new ImageView(activity);
                    photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    photo.setBackground(shape(selectedCard,0,20,activity));
                    photo.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
                    photo.setClipToOutline(true);
                    row.addView(photo,new LinearLayout.LayoutParams(dp(activity,40),dp(activity,40)));
                    TextView initials=label(activity,option.title.isEmpty()?"?":option.title.substring(0,1),16,true,option.accent);
                    initials.setGravity(Gravity.CENTER);
                    initials.setBackground(shape(selectedCard,0,20,activity));
                    row.addView(initials,new LinearLayout.LayoutParams(dp(activity,40),dp(activity,40)));
                    CollaboratorProfilePhotoLoader.load(activity,photo,initials,"",option.workerId);
                } else {
                    ImageView icon=new ImageView(activity);
                    icon.setImageResource(option.icon);
                    ImageViewCompat.setImageTintList(icon,ColorStateList.valueOf(option.accent));
                    icon.setPadding(dp(activity,10),dp(activity,10),dp(activity,10),dp(activity,10));
                    icon.setBackground(shape(selectedCard,0,12,activity));
                    row.addView(icon,new LinearLayout.LayoutParams(dp(activity,42),dp(activity,42)));
                }
                LinearLayout text=new LinearLayout(activity);
                text.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams textParams=new LinearLayout.LayoutParams(0,-2,1);
                textParams.leftMargin=dp(activity,12);
                row.addView(text,textParams);
                text.addView(label(activity,option.title,14,true,primary));
                if (option.detail!=null && !option.detail.isEmpty()) {
                    TextView detail=label(activity,option.detail,12,false,secondary);
                    detail.setPadding(0,dp(activity,3),0,0);
                    text.addView(detail);
                }
                if (!informational) {
                    TextView mark=label(activity,checked?"✓":"",16,true,checked?Color.WHITE:secondary);
                    mark.setGravity(Gravity.CENTER);
                    mark.setBackground(shape(checked?purple:card,border,11,activity));
                    row.addView(mark,new LinearLayout.LayoutParams(dp(activity,22),dp(activity,22)));
                    row.setContentDescription(option.title+(checked?", seleccionado":""));
                    row.setOnClickListener(v->{
                        if (multiple) {
                            if (!draft.add(option.id)) draft.remove(option.id);
                        } else {
                            draft.clear(); draft.add(option.id);
                        }
                        render[0].run();
                    });
                } else row.setContentDescription(option.title+", "+option.detail);
            }
            counter.setText((informational?"Entregas sin recibir: ":multiple?draft.size()+" seleccionados · ":"")+matches
                    +(informational?"":" opciones")
                    +(matches>80?" · mostrando 80":""));
        };
        if (options.size()>8) search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int start,int count,int after) { }
            public void onTextChanged(CharSequence s,int start,int before,int count) { render[0].run(); }
            public void afterTextChanged(Editable s) { }
        });
        render[0].run();

        if (!informational) {
            TextView apply=label(activity,"✓  Confirmar selección",15,true,Color.WHITE);
            apply.setGravity(Gravity.CENTER);
            apply.setBackground(shape(purple,0,15,activity));
            LinearLayout.LayoutParams applyParams=new LinearLayout.LayoutParams(-1,dp(activity,52));
            applyParams.topMargin=dp(activity,10);
            root.addView(apply,applyParams);
            apply.setOnClickListener(v->{confirm.accept(new LinkedHashSet<>(draft));dialog.dismiss();});
        }
        TextView cancel=label(activity,informational?"Cerrar":"Cancelar",14,false,secondary);
        cancel.setGravity(Gravity.CENTER);
        root.addView(cancel,new LinearLayout.LayoutParams(-1,dp(activity,48)));
        cancel.setOnClickListener(v->dialog.dismiss());

        dialog.setContentView(root);
        dialog.setOnShowListener(d->{
            View frame=dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if(frame!=null) {
                frame.setBackgroundColor(Color.TRANSPARENT);
                BottomSheetBehavior<View> behavior=BottomSheetBehavior.from(frame);
                behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
                behavior.setSkipCollapsed(true);
                behavior.setHideable(false);
                behavior.setDraggable(false);
            }
            if(dialog.getWindow()!=null) {
                dialog.getWindow().setNavigationBarColor(surface);
                dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            }
        });
        dialog.show();
    }

    private static TextView label(Activity activity,String text,int sp,boolean bold,int color) {
        TextView view=new TextView(activity);
        view.setText(text);
        view.setTextSize(sp);
        view.setTextColor(color);
        if(bold) view.setTypeface(null,android.graphics.Typeface.BOLD);
        return view;
    }

    private static GradientDrawable shape(int fill,int stroke,int radius,Activity activity) {
        GradientDrawable shape=new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(dp(activity,radius));
        if(stroke!=0) shape.setStroke(dp(activity,1),stroke);
        return shape;
    }

    private static int dp(Activity activity,float value) {
        return Math.round(value*activity.getResources().getDisplayMetrics().density);
    }
}
