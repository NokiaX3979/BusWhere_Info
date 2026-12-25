package dev.nx.businfo.ui.fragment;

import android.content.Context;
import android.view.View;
import android.widget.TextView;

import java.util.List;

import dev.nx.businfo.R;
import dev.nx.businfo.model.Models.RecentItem;
import dev.nx.businfo.store.Prefs;
import dev.nx.businfo.ui.LineActivity;
import dev.nx.businfo.ui.StopActivity;

/** 首页 Tab 2：最近使用（线路 + 站点，共用 20 条）。 */
public class RecentFragment extends BaseListFragment<RecentItem> {

    @Override
    protected int itemLayoutRes() {
        return R.layout.item_recent;
    }

    @Override
    protected int emptyTextRes() {
        return R.string.empty_recent;
    }

    @Override
    protected void bindItem(View row, RecentItem r) {
        boolean isLine = Prefs.KIND_LINE.equals(r.kind);
        ((TextView) row.findViewById(R.id.name)).setText(r.name);
        TextView sub = (TextView) row.findViewById(R.id.sub);
        sub.setText(isLine ? r.sub : "");
        sub.setVisibility(isLine && r.sub != null && r.sub.length() > 0 ? View.VISIBLE : View.GONE);
        ((TextView) row.findViewById(R.id.kind)).setText(isLine ? "线路" : "站点");
    }

    @Override
    protected void openItem(RecentItem r) {
        if (Prefs.KIND_LINE.equals(r.kind)) {
            String sub = r.sub == null ? "" : r.sub;
            String start = "";
            String end = "";
            int idx = sub.indexOf(" → ");
            if (idx > 0) {
                start = sub.substring(0, idx);
                end = sub.substring(idx + 3);
            }
            startActivity(LineActivity.intent(getActivity(), r.id, r.name, start, end, null, null, -1));
        } else {
            startActivity(StopActivity.intent(getActivity(), r.id, r.name));
        }
    }

    @Override
    protected String deleteTitle(RecentItem r) {
        return r.name;
    }

    @Override
    protected String deleteMessage() {
        return "删除这条最近使用记录？";
    }

    @Override
    protected String deleteActionText() {
        return "删除";
    }

    @Override
    protected List<RecentItem> loadItems(Context c, String cityId) {
        return Prefs.getRecent(c, cityId);
    }

    @Override
    protected void removeItem(Context c, RecentItem r) {
        Prefs.removeRecent(c, r.kind, r.id);
    }
}
