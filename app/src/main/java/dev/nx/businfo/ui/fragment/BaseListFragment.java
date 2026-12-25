package dev.nx.businfo.ui.fragment;

import android.app.AlertDialog;
import android.app.Fragment;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import dev.nx.businfo.R;
import dev.nx.businfo.model.Models.City;
import dev.nx.businfo.store.Prefs;
import dev.nx.businfo.ui.Refreshable;
import dev.nx.businfo.ui.SearchActivity;

/**
 * 首页"收藏线路 / 最近使用"两个列表 Tab 的公共骨架：
 * 空态（提示 + 去搜索）、列表适配器、点击打开、长按确认删除、切到该页时重新读取本地数据。
 */
public abstract class BaseListFragment<T> extends Fragment implements Refreshable {

    protected ListView list;
    private View empty;
    protected final List<T> data = new ArrayList<T>();
    private BaseAdapter adapter;

    protected abstract int itemLayoutRes();

    protected abstract int emptyTextRes();

    /** 绑定一行内容（name / sub 等）。 */
    protected abstract void bindItem(View row, T item);

    /** 点击一行。 */
    protected abstract void openItem(T item);

    /** 长按删除确认框的标题（线路名 / 站名）、正文、左侧动作按钮文字（右侧固定“取消”）。 */
    protected abstract String deleteTitle(T item);

    protected abstract String deleteMessage();

    /** 确认框左侧动作按钮文字（“确认”/“删除”）；右侧固定是“取消”。 */
    protected abstract String deleteActionText();

    /** 读取当前城市的列表数据。 */
    protected abstract List<T> loadItems(Context c, String cityId);

    /** 从本地记忆里删掉一条。 */
    protected abstract void removeItem(Context c, T item);

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        View root = inflater.inflate(R.layout.fragment_list, container, false);
        list = (ListView) root.findViewById(R.id.list);
        empty = root.findViewById(R.id.empty);
        TextView emptyText = (TextView) root.findViewById(R.id.empty_text);
        Button emptyBtn = (Button) root.findViewById(R.id.empty_btn);
        root.findViewById(R.id.empty_btn2).setVisibility(View.GONE);
        emptyText.setText(emptyTextRes());
        emptyBtn.setText(R.string.go_search);
        emptyBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(getActivity(), SearchActivity.class));
            }
        });

        adapter = new BaseAdapter() {
            @Override
            public int getCount() {
                return data.size();
            }

            @Override
            public Object getItem(int position) {
                return data.get(position);
            }

            @Override
            public long getItemId(int position) {
                return position;
            }

            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                View v = convertView;
                if (v == null) {
                    v = LayoutInflater.from(getActivity()).inflate(itemLayoutRes(), parent, false);
                }
                bindItem(v, data.get(position));
                return v;
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                openItem(data.get(position));
            }
        });
        list.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override
            public boolean onItemLongClick(AdapterView<?> parent, View view, int position, long id) {
                final T item = data.get(position);
                new AlertDialog.Builder(getActivity())
                        .setTitle(deleteTitle(item))
                        .setMessage(deleteMessage())
                        // 左侧放动作按钮（确认/删除），右侧放“取消”，避免“取消”和“取消关注”并排分不清
                        .setNegativeButton(deleteActionText(), new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                removeItem(getActivity(), item);
                                reload();
                            }
                        })
                        .setPositiveButton(R.string.cancel, null)
                        .show();
                return true;
            }
        });
        reload();
        return root;
    }

    @Override
    public void onShown() {
        reload();
    }

    @Override
    public void onHidden() {
    }

    @Override
    public void onRefreshRequested(Runnable done) {
        reload();
        if (done != null) {
            done.run();
        }
    }

    private void reload() {
        if (getActivity() == null || adapter == null) {
            return;
        }
        City city = Prefs.getCity(getActivity());
        data.clear();
        if (city != null) {
            data.addAll(loadItems(getActivity(), city.id));
        }
        adapter.notifyDataSetChanged();
        boolean isEmpty = data.isEmpty();
        empty.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
        list.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
    }
}
