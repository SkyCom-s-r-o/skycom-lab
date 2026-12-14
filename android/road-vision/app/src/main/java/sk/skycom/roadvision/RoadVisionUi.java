package sk.skycom.roadvision;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.MaterialColors;

/** Shared Material 3 components; use theme color roles rather than fixed UI colors. */
final class RoadVisionUi {
    private RoadVisionUi(){}
    static int dp(Context c,int x){return Math.round(x*c.getResources().getDisplayMetrics().density);}
    static int color(Context c,int attr,int fallback){return MaterialColors.getColor(c,attr,fallback);}
    static int surface(Context c){return color(c,com.google.android.material.R.attr.colorSurface,Color.WHITE);}
    static int onSurface(Context c){return color(c,com.google.android.material.R.attr.colorOnSurface,Color.BLACK);}
    static TextView text(Context c,String value,int size){TextView v=new TextView(c);v.setText(value);v.setTextSize(size);v.setTextColor(onSurface(c));return v;}
    static MaterialButton button(Context c,String label,View.OnClickListener action){
        MaterialButton b=new MaterialButton(c,null,com.google.android.material.R.attr.materialButtonOutlinedStyle);
        b.setText(label);b.setAllCaps(false);b.setMinHeight(dp(c,48));b.setMinWidth(0);b.setMinimumWidth(0);b.setPadding(dp(c,8),0,dp(c,8),0);b.setOnClickListener(action);return b;
    }
    static MaterialButton primary(Context c,String label,View.OnClickListener action){MaterialButton b=new MaterialButton(c);b.setText(label);b.setAllCaps(false);b.setMinHeight(dp(c,48));b.setMinWidth(0);b.setMinimumWidth(0);b.setPadding(dp(c,8),0,dp(c,8),0);b.setOnClickListener(action);return b;}
    static MaterialButton segment(Context c,String label){MaterialButton b=button(c,label,null);b.setCheckable(true);b.setMaxLines(1);return b;}
    static MaterialButton icon(Context c,int drawable,String label,View.OnClickListener action){return configureIcon(c,new MaterialButton(c,null,com.google.android.material.R.attr.materialButtonOutlinedStyle),drawable,label,action);}
    static MaterialButton primaryIcon(Context c,int drawable,String label,View.OnClickListener action){return configureIcon(c,new MaterialButton(c),drawable,label,action);}
    private static MaterialButton configureIcon(Context c,MaterialButton b,int drawable,String label,View.OnClickListener action){
        b.setText("");b.setIconResource(drawable);b.setIconTint(b.getTextColors());b.setIconSize(dp(c,24));b.setIconPadding(0);b.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START);b.setMinWidth(0);b.setMinimumWidth(0);b.setPadding(0,0,0,0);b.setContentDescription(label);b.setTooltipText(label);b.setOnClickListener(action);return b;
    }
    static LinearLayout section(Context c,LinearLayout parent,String heading,String description){
        MaterialCardView card=new MaterialCardView(c);card.setRadius(dp(c,20));card.setCardElevation(0);card.setStrokeWidth(dp(c,1));card.setStrokeColor(color(c,com.google.android.material.R.attr.colorOutline,0xff888888));card.setCardBackgroundColor(surface(c));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(c,12);parent.addView(card,lp);
        LinearLayout content=new LinearLayout(c);content.setOrientation(LinearLayout.VERTICAL);content.setPadding(dp(c,16),dp(c,12),dp(c,16),dp(c,12));card.addView(content);
        TextView title=text(c,heading,18);title.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));content.addView(title);
        TextView subtitle=text(c,description,12);subtitle.setTextColor(color(c,com.google.android.material.R.attr.colorOnSurfaceVariant,onSurface(c)));subtitle.setPadding(0,dp(c,4),0,dp(c,8));content.addView(subtitle);
        return content;
    }
}
