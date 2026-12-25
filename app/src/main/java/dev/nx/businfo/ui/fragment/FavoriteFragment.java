package dev.nx.businfo.ui.fragment;

import android.content.Context;
import android.view.View;
import android.widget.TextView;

import java.util.List;

import dev.nx.businfo.R;
import dev.nx.businfo.model.Models.FavoriteLine;
import dev.nx.businfo.store.Prefs;
import dev.nx.businfo.ui.LineActivity;

/** 首页 Tab 1：收藏线路（默认）。 */
public class FavoriteFragment extends BaseListFragment<FavoriteLine> {

    @Override
    protected int itemLayoutRes() {
        return R.layout.item_favorite_line;
    }

    @Override
    protected int emptyTextRes() {
        return R.string.empty_favorite;
    }

    @Override
    protected void bindItem(View row, FavoriteLine f) {
        ((TextView) row.findViewById(R.id.name)).setText(f.name);
        ((TextView) row.findViewById(R.id.sub)).setText(f.startSn + " → " + f.endSn);
    }

    @Override
    protected void openItem(FavoriteLine f) {
        startActivity(LineActivity.intent(getActivity(), f.lineId, f.name, f.startSn, f.endSn, null, null, -1));
    }

    @Override
    protected String deleteTitle(FavoriteLine f) {
        return f.name;
    }

    @Override
    protected String deleteMessage() {
        return "取消关注这条线路？";
    }

    @Override
    protected String deleteActionText() {
        return "确认";
    }

    @Override
    protected List<FavoriteLine> loadItems(Context c, String cityId) {
        return Prefs.getFavorites(c, cityId);
    }

    @Override
    protected void removeItem(Context c, FavoriteLine f) {
        Prefs.removeFavorite(c, f.lineId);
    }
}
