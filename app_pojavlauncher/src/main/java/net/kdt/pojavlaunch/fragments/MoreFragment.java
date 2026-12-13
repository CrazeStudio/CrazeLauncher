package net.kdt.pojavlaunch.fragments;

import static net.kdt.pojavlaunch.Tools.openPath;
import static net.kdt.pojavlaunch.Tools.shareLog;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.util.Xml;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.graphics.drawable.RoundedBitmapDrawable;
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory;
import androidx.fragment.app.Fragment;

import org.json.JSONArray;
import org.json.JSONObject;
import org.xmlpull.v1.XmlPullParser;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import git.artdeell.mojo.R;
import net.kdt.pojavlaunch.PojavApplication;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.contracts.OpenDocumentWithExtension;
import net.kdt.pojavlaunch.instances.Instance;
import net.kdt.pojavlaunch.instances.Instances;
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper;
import net.kdt.pojavlaunch.utils.CrazeAnimationUtils;
import net.kdt.pojavlaunch.utils.FileUtils;

public class MoreFragment extends Fragment {
    public static final String TAG = "MoreFragment";

    private static final String LAUNCHER_NEWS_V2_URL = "https://launchercontent.mojang.com/v2/news.json";
    private static final String LAUNCHER_NEWS_V1_URL = "https://launchercontent.mojang.com/news.json";
    private static final String LAUNCHER_CONTENT_BASE = "https://launchercontent.mojang.com";
    private static final String NEWS_RSS_FALLBACK_URL = "https://www.minecraft.net/en-us/feeds/community-content/rss";
    private static final int MAX_ARTICLES = 12;
    private static final int MAX_FEED_EVENTS = 50_000;
    private static final int MAX_IMAGE_BYTES = 3_000_000;
    private static final long NEWS_CACHE_TTL_MS = 5 * 60 * 1000L;
    private static final Pattern IMAGE_TAG_PATTERN = Pattern.compile("(?i)<img[^>]+(?:src|data-src)\\s*=\\s*['\"]([^'\"]+)['\"]");

    private static final LruCache<String, Bitmap> IMAGE_CACHE = new LruCache<String, Bitmap>(6 * 1024 * 1024) {
        @Override
        protected int sizeOf(@NonNull String key, @NonNull Bitmap bitmap) {
            return bitmap.getByteCount();
        }
    };
    private static volatile List<NewsItem> sNewsCache;
    private static volatile long sNewsCacheTimestamp;

    private final Handler mMainHandler = new Handler(Looper.getMainLooper());
    private final ActivityResultLauncher<Object> mModInstallerLauncher =
            registerForActivityResult(new OpenDocumentWithExtension("jar"), data -> {
                if (data != null) Tools.launchModInstaller(requireContext(), data);
            });

    private LinearLayout mNewsList;
    private TextView mNewsStatus;
    private ProgressBar mNewsProgress;
    private int mNewsRequestId;

    public MoreFragment() {
        super(R.layout.fragment_more);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        mNewsList = view.findViewById(R.id.more_news_list);
        mNewsStatus = view.findViewById(R.id.more_news_status);
        mNewsProgress = view.findViewById(R.id.more_news_progress);
        View refreshButton = view.findViewById(R.id.more_news_refresh);
        if (refreshButton != null) {
            CrazeAnimationUtils.attachTouchFeedback(refreshButton);
            refreshButton.setOnClickListener(v -> loadNews(true));
        }

        ViewGroup actions = view.findViewById(R.id.more_actions_container);
        if (actions != null) buildActionCards(actions);
        loadNews(false);
        CrazeAnimationUtils.animateEntrance(view, 0);
    }

    @Override
    public void onDestroyView() {
        mNewsRequestId++;
        mNewsList = null;
        mNewsStatus = null;
        mNewsProgress = null;
        super.onDestroyView();
    }

    private void loadNews(boolean forceRefresh) {
        if (mNewsList == null || mNewsStatus == null) return;
        final int requestId = ++mNewsRequestId;
        List<NewsItem> cached = sNewsCache;
        if (!forceRefresh && cached != null && !cached.isEmpty()
                && System.currentTimeMillis() - sNewsCacheTimestamp < NEWS_CACHE_TTL_MS) {
            if (mNewsProgress != null) mNewsProgress.setVisibility(View.GONE);
            showNews(cached, requestId, "Official Minecraft Launcher news");
            return;
        }
        mNewsStatus.setText("Loading latest Minecraft news\u2026");
        if (mNewsProgress != null) mNewsProgress.setVisibility(View.VISIBLE);

        PojavApplication.sExecutorService.execute(() -> {
            List<NewsItem> articles = null;
            Exception failure = null;
            try {
                articles = fetchNews();
            } catch (Exception e) {
                failure = e;
            }

            final List<NewsItem> result = articles;
            final Exception error = failure;
            mMainHandler.post(() -> {
                if (requestId != mNewsRequestId || !isAdded() || mNewsList == null || mNewsStatus == null) return;
                if (mNewsProgress != null) mNewsProgress.setVisibility(View.GONE);
                if (error != null || result == null || result.isEmpty()) {
                    List<NewsItem> previous = sNewsCache;
                    if (previous != null && !previous.isEmpty()) {
                        showNews(previous, requestId, "Offline \u2014 showing cached Minecraft news");
                    } else {
                        mNewsList.removeAllViews();
                        mNewsStatus.setText("Couldn't load Minecraft news. Check your connection and tap Refresh.");
                    }
                    return;
                }

                sNewsCache = result;
                sNewsCacheTimestamp = System.currentTimeMillis();
                showNews(result, requestId, "Official Minecraft Launcher news");
            });
        });
    }

    private void showNews(List<NewsItem> articles, int requestId, String status) {
        if (mNewsList == null || mNewsStatus == null) return;
        mNewsStatus.setText(status);
        mNewsList.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        for (NewsItem article : articles) {
            View card = inflater.inflate(R.layout.item_minecraft_news, mNewsList, false);
            ImageView image = card.findViewById(R.id.minecraft_news_image);
            TextView category = card.findViewById(R.id.minecraft_news_category);
            TextView date = card.findViewById(R.id.minecraft_news_date);
            TextView title = card.findViewById(R.id.minecraft_news_title);
            TextView summary = card.findViewById(R.id.minecraft_news_summary);
            if (category != null) {
                if (article.category != null && !article.category.isEmpty()) {
                    category.setText(article.category.toUpperCase(Locale.US));
                    category.setVisibility(View.VISIBLE);
                } else {
                    category.setVisibility(View.GONE);
                }
            }
            title.setText(article.title);
            date.setText(article.date);
            summary.setText(article.summary);
            loadThumbnail(image, article.imageUrl, requestId);
            CrazeAnimationUtils.attachTouchFeedback(card);
            card.setOnClickListener(v -> openArticle(article.link));
            mNewsList.addView(card);
        }
    }

    private List<NewsItem> fetchNews() throws Exception {
        Exception lastError = null;
        for (String jsonUrl : new String[]{LAUNCHER_NEWS_V2_URL, LAUNCHER_NEWS_V1_URL}) {
            try {
                List<NewsItem> items = fetchLauncherJsonNews(jsonUrl);
                if (!items.isEmpty()) return items;
            } catch (Exception e) {
                lastError = e;
            }
        }
        try {
            List<NewsItem> rssItems = fetchRssNews();
            if (!rssItems.isEmpty()) return rssItems;
        } catch (Exception e) {
            lastError = e;
        }
        if (lastError != null) throw lastError;
        return new ArrayList<>();
    }

    private List<NewsItem> fetchLauncherJsonNews(String feedUrl) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(feedUrl).openConnection();
        connection.setConnectTimeout(8000);
        connection.setReadTimeout(8000);
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("User-Agent", "CrazeLauncher/1.0");
        connection.setInstanceFollowRedirects(true);
        try {
            int code = connection.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new IllegalStateException("HTTP " + code);
            }
            String jsonStr;
            try (InputStream input = connection.getInputStream()) {
                jsonStr = Tools.read(input);
            }
            JSONObject root = new JSONObject(jsonStr);
            JSONArray entries = root.optJSONArray("entries");
            List<NewsItem> articles = new ArrayList<>();
            if (entries == null) return articles;

            for (int i = 0; i < entries.length() && articles.size() < MAX_ARTICLES; i++) {
                JSONObject entry = entries.optJSONObject(i);
                if (entry == null) continue;
                String title = entry.optString("title", "").trim();
                String link = entry.optString("readMoreLink", "").trim();
                if (link.isEmpty()) link = entry.optString("link", "").trim();
                if (title.isEmpty() || !isMinecraftUrl(link)) continue;

                NewsItem item = new NewsItem();
                item.title = title;
                item.link = link;
                item.category = entry.optString("category", "").trim();
                item.rawDate = entry.optString("date", "").trim();
                item.summary = plainText(entry.optString("text", ""));

                JSONObject imgObj = entry.optJSONObject("newsPageImage");
                if (imgObj == null) imgObj = entry.optJSONObject("playPageImage");
                if (imgObj != null) {
                    String rawImg = imgObj.optString("url", "").trim();
                    if (!rawImg.isEmpty()) {
                        item.imageUrl = normalizeLauncherImageUrl(rawImg);
                    }
                }
                item.finish();
                articles.add(item);
            }
            return articles;
        } finally {
            connection.disconnect();
        }
    }

    private List<NewsItem> fetchRssNews() throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(NEWS_RSS_FALLBACK_URL).openConnection();
        connection.setConnectTimeout(7000);
        connection.setReadTimeout(7000);
        connection.setRequestProperty("Accept", "application/rss+xml, application/xml, text/xml");
        connection.setRequestProperty("User-Agent", "CrazeLauncher/1.0");
        connection.setInstanceFollowRedirects(true);
        try {
            int responseCode = connection.getResponseCode();
            if (responseCode < 200 || responseCode >= 300) {
                throw new IllegalStateException("Minecraft news RSS returned HTTP " + responseCode);
            }
            try (InputStream input = connection.getInputStream()) {
                return parseRssNews(input);
            }
        } finally {
            connection.disconnect();
        }
    }

    private List<NewsItem> parseRssNews(InputStream input) throws Exception {
        XmlPullParser parser = Xml.newPullParser();
        parser.setInput(input, "UTF-8");
        List<NewsItem> articles = new ArrayList<>();
        NewsItem current = null;
        int itemDepth = -1;
        int captureDepth = -1;
        String captureField = null;
        StringBuilder capturedText = new StringBuilder();
        int event = parser.getEventType();
        int eventCount = 0;

        while (event != XmlPullParser.END_DOCUMENT && articles.size() < MAX_ARTICLES && eventCount++ < MAX_FEED_EVENTS) {
            String tag = parser.getName() == null ? "" : parser.getName().toLowerCase(Locale.US);
            String localTag = tag.contains(":") ? tag.substring(tag.lastIndexOf(':') + 1) : tag;
            int depth = parser.getDepth();

            if (event == XmlPullParser.START_TAG) {
                if ("item".equals(localTag)) {
                    current = new NewsItem();
                    itemDepth = depth;
                } else if (current != null) {
                    if (depth == itemDepth + 1 && isTextField(localTag)) {
                        captureField = localTag;
                        captureDepth = depth;
                        capturedText.setLength(0);
                        if ("link".equals(localTag)) {
                            String href = getAttribute(parser, "href");
                            if (href != null) current.link = href;
                        }
                    }
                    if ("thumbnail".equals(localTag) || "content".equals(localTag) || "enclosure".equals(localTag) || "img".equals(localTag)) {
                        String imageUrl = firstNonEmpty(getAttribute(parser, "url"), getAttribute(parser, "src"), getAttribute(parser, "data-src"));
                        if (imageUrl != null && current.imageUrl == null) current.imageUrl = normalizeImageUrl(imageUrl);
                    }
                }
            } else if ((event == XmlPullParser.TEXT || event == XmlPullParser.CDSECT) && current != null && captureField != null) {
                capturedText.append(parser.getText());
            } else if (event == XmlPullParser.END_TAG && current != null) {
                if (captureField != null && depth == captureDepth && localTag.equals(captureField)) {
                    applyField(current, captureField, capturedText.toString());
                    captureField = null;
                    captureDepth = -1;
                    capturedText.setLength(0);
                }

                if ("item".equals(localTag) && depth == itemDepth) {
                    current.finish();
                    if (isMinecraftUrl(current.link) && current.title != null && !current.title.isEmpty()) {
                        articles.add(current);
                    }
                    current = null;
                    itemDepth = -1;
                }
            }
            event = parser.next();
        }
        return articles;
    }

    private static boolean isTextField(String tag) {
        return "title".equals(tag) || "link".equals(tag) || "description".equals(tag)
                || "summary".equals(tag) || "pubdate".equals(tag) || "date".equals(tag)
                || "encoded".equals(tag);
    }

    private static String getAttribute(XmlPullParser parser, String wantedName) {
        for (int i = 0; i < parser.getAttributeCount(); i++) {
            String name = parser.getAttributeName(i);
            if (wantedName.equalsIgnoreCase(name) || wantedName.equalsIgnoreCase(parser.getAttributePrefix(i) + ":" + name)) {
                return parser.getAttributeValue(i);
            }
        }
        return null;
    }

    private static void applyField(NewsItem item, String field, String rawValue) {
        String value = rawValue == null ? "" : rawValue.trim();
        if ("title".equals(field)) {
            item.title = plainText(value);
        } else if ("link".equals(field) && !value.isEmpty()) {
            item.link = value;
        } else if ("description".equals(field) || "summary".equals(field) || "encoded".equals(field)) {
            if (item.imageUrl == null) {
                Matcher matcher = IMAGE_TAG_PATTERN.matcher(value);
                if (matcher.find()) item.imageUrl = normalizeImageUrl(matcher.group(1));
            }
            if (item.summary == null || item.summary.isEmpty()) item.summary = plainText(value);
        } else if (("pubdate".equals(field) || "date".equals(field)) && item.rawDate == null) {
            item.rawDate = value;
        }
    }

    private static String plainText(String value) {
        if (value == null || value.isEmpty()) return "";
        String text = android.text.Html.fromHtml(value).toString();
        return text.replaceAll("\\s+", " ").trim();
    }

    private static String normalizeLauncherImageUrl(String value) {
        if (value == null || value.isEmpty()) return null;
        if (value.startsWith("http://") || value.startsWith("https://")) return value;
        if (value.startsWith("//")) return "https:" + value;
        if (value.startsWith("/")) return LAUNCHER_CONTENT_BASE + value;
        return LAUNCHER_CONTENT_BASE + "/" + value;
    }

    private static String normalizeImageUrl(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        try {
            URL normalized;
            if (trimmed.startsWith("//")) normalized = new URL("https:" + trimmed);
            else if (trimmed.startsWith("/")) normalized = new URL("https://www.minecraft.net" + trimmed);
            else normalized = new URL(trimmed);
            return "https".equalsIgnoreCase(normalized.getProtocol()) ? normalized.toString() : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static boolean isMinecraftUrl(String value) {
        if (value == null || value.isEmpty()) return false;
        try {
            Uri uri = Uri.parse(value);
            String host = uri.getHost();
            return "https".equalsIgnoreCase(uri.getScheme()) && host != null
                    && ("minecraft.net".equalsIgnoreCase(host)
                    || host.toLowerCase(Locale.US).endsWith(".minecraft.net")
                    || "feedback.minecraft.net".equalsIgnoreCase(host));
        } catch (Exception ignored) {
            return false;
        }
    }

    private static String firstNonEmpty(String first, String second, String third) {
        if (first != null && !first.trim().isEmpty()) return first;
        if (second != null && !second.trim().isEmpty()) return second;
        if (third != null && !third.trim().isEmpty()) return third;
        return null;
    }

    private void loadThumbnail(ImageView imageView, String imageUrl, int requestId) {
        imageView.setImageResource(R.drawable.ic_craze_cube);
        imageView.setColorFilter(Color.LTGRAY);
        if (imageUrl == null || imageUrl.isEmpty()) return;
        imageView.setTag(imageUrl);
        Bitmap cached = IMAGE_CACHE.get(imageUrl);
        if (cached != null) {
            setRoundedThumbnail(imageView, cached);
            return;
        }

        WeakReference<MoreFragment> fragmentReference = new WeakReference<>(this);
        WeakReference<ImageView> imageReference = new WeakReference<>(imageView);
        Handler mainHandler = mMainHandler;
        PojavApplication.sExecutorService.execute(() -> {
            Bitmap bitmap = downloadThumbnail(imageUrl);
            if (bitmap == null) return;
            IMAGE_CACHE.put(imageUrl, bitmap);
            mainHandler.post(() -> {
                MoreFragment fragment = fragmentReference.get();
                ImageView target = imageReference.get();
                if (fragment != null && target != null && requestId == fragment.mNewsRequestId
                        && fragment.mNewsList != null && imageUrl.equals(target.getTag())) {
                    fragment.setRoundedThumbnail(target, bitmap);
                }
            });
        });
    }

    private void setRoundedThumbnail(ImageView imageView, Bitmap bitmap) {
        imageView.setColorFilter((android.graphics.ColorFilter) null);
        if (isAdded()) {
            RoundedBitmapDrawable rounded = RoundedBitmapDrawableFactory.create(getResources(), bitmap);
            rounded.setCornerRadius(dp(10));
            imageView.setImageDrawable(rounded);
        } else {
            imageView.setImageBitmap(bitmap);
        }
    }

    private static Bitmap downloadThumbnail(String imageUrl) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(imageUrl).openConnection();
            connection.setConnectTimeout(6000);
            connection.setReadTimeout(6000);
            connection.setRequestProperty("Accept", "image/webp,image/png,image/jpeg,image/*,*/*");
            connection.setRequestProperty("User-Agent", "CrazeLauncher/1.0");
            if (connection.getResponseCode() < 200 || connection.getResponseCode() >= 300) return null;

            try (InputStream input = connection.getInputStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int total = 0;
                int read;
                while ((read = input.read(buffer)) != -1 && total < MAX_IMAGE_BYTES) {
                    int allowed = Math.min(read, MAX_IMAGE_BYTES - total);
                    output.write(buffer, 0, allowed);
                    total += allowed;
                    if (total >= MAX_IMAGE_BYTES) break;
                }
                byte[] bytes = output.toByteArray();
                BitmapFactory.Options bounds = new BitmapFactory.Options();
                bounds.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;

                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inSampleSize = 1;
                while (bounds.outWidth / options.inSampleSize > 640 || bounds.outHeight / options.inSampleSize > 480) {
                    options.inSampleSize *= 2;
                }
                return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
            }
        } catch (Exception ignored) {
            return null;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static String formatDate(String rawDate) {
        if (rawDate == null || rawDate.isEmpty()) return "MINECRAFT.NET";
        String[] patterns = {"yyyy-MM-dd", "EEE, dd MMM yyyy HH:mm:ss zzz", "yyyy-MM-dd'T'HH:mm:ss'Z'"};
        for (String pattern : patterns) {
            try {
                Date date = new SimpleDateFormat(pattern, Locale.US).parse(rawDate);
                if (date != null) return new SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(date);
            } catch (ParseException ignored) {}
        }
        return rawDate;
    }

    private static class NewsItem {
        String title;
        String link;
        String summary;
        String category;
        String imageUrl;
        String rawDate;
        String date;

        void finish() {
            if (summary == null || summary.isEmpty()) summary = title == null ? "" : title;
            if (summary.length() > 220) summary = summary.substring(0, 217).trim() + "\u2026";
            date = formatDate(rawDate);
        }
    }

    private void buildActionCards(ViewGroup container) {
        container.removeAllViews();
        addActionRow(container, "Browse mods", v -> openProjectBrowser("mod"), "Open mods folder", v -> openModsFolder());
        addActionRow(container, "Downloads", v -> showDownloadsMenu(), "Resource packs", v -> openProjectBrowser("resourcepack"));
        addActionRow(container, "Shaders", v -> openProjectBrowser("shader"), "Share logs", v -> shareLog(requireContext()));
        addActionRow(container, "Game files", v -> openGameDirectory(), "Install JAR", v -> runInstallerWithConfirmation());
        addActionRow(container, "Discord", v -> Tools.openURL(requireActivity(), getString(R.string.social_media_invite)), "GitHub", v -> Tools.openURL(requireActivity(), "https://github.com/CrazeStudio/CrazeLauncher"));
        addActionRow(container, "About CrazeLauncher", v -> showAboutDialog(), null, null);
    }

    private void addActionRow(ViewGroup parent, String firstTitle, View.OnClickListener firstClick,
                              String secondTitle, View.OnClickListener secondClick) {
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        View first = createActionCard(firstTitle, firstClick);
        LinearLayout.LayoutParams firstParams = new LinearLayout.LayoutParams(0, dp(46), 1f);
        firstParams.setMargins(0, 0, dp(5), dp(7));
        row.addView(first, firstParams);

        if (secondTitle != null) {
            View second = createActionCard(secondTitle, secondClick);
            LinearLayout.LayoutParams secondParams = new LinearLayout.LayoutParams(0, dp(46), 1f);
            secondParams.setMargins(dp(5), 0, 0, dp(7));
            row.addView(second, secondParams);
        } else {
            View spacer = new View(requireContext());
            row.addView(spacer, new LinearLayout.LayoutParams(0, dp(46), 1f));
        }
        parent.addView(row, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private View createActionCard(String title, View.OnClickListener clickListener) {
        LinearLayout card = new LinearLayout(requireContext());
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(12), 0, dp(10), 0);
        card.setBackgroundResource(R.drawable.bg_craze_card_clickable);
        card.setClickable(true);
        card.setFocusable(true);
        CrazeAnimationUtils.attachTouchFeedback(card);
        card.setOnClickListener(clickListener);

        TextView label = new TextView(requireContext());
        label.setText(title);
        label.setTextColor(getResources().getColor(R.color.craze_text_secondary));
        label.setTextSize(12);
        label.setMaxLines(1);
        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        card.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        ImageView chevron = new ImageView(requireContext());
        chevron.setImageResource(R.drawable.ic_craze_chevron_right);
        chevron.setColorFilter(getResources().getColor(R.color.craze_text_muted));
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(16), dp(16));
        iconParams.gravity = Gravity.CENTER_VERTICAL;
        card.addView(chevron, iconParams);
        return card;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void openArticle(String link) {
        if (isMinecraftUrl(link)) Tools.openURL(requireActivity(), link);
    }

    private void openProjectBrowser(String projectType) {
        Bundle args = new Bundle();
        args.putString(SearchModFragment.ARG_PROJECT_TYPE, projectType);
        args.putBoolean(SearchModFragment.ARG_IS_MODPACK, "modpack".equals(projectType));
        Tools.swapFragment(requireActivity(), SearchModFragment.class, SearchModFragment.TAG, args);
    }

    private void showDownloadsMenu() {
        View dialogView = getLayoutInflater().inflate(R.layout.dialog_download_manager, null);
        AlertDialog dialog = new AlertDialog.Builder(requireContext()).setView(dialogView).create();
        dialog.setOnShowListener(ignored -> {
            View versions = dialogView.findViewById(R.id.option_download_versions);
            View mods = dialogView.findViewById(R.id.option_browse_mods);
            View editor = dialogView.findViewById(R.id.option_instance_editor);
            if (versions != null) versions.setOnClickListener(v -> {
                dialog.dismiss();
                Tools.swapFragment(requireActivity(), ProfileTypeSelectFragment.class, ProfileTypeSelectFragment.TAG, null);
            });
            if (mods != null) mods.setOnClickListener(v -> {
                dialog.dismiss();
                openProjectBrowser("mod");
            });
            if (editor != null) editor.setOnClickListener(v -> {
                dialog.dismiss();
                Tools.swapFragment(requireActivity(), InstanceEditorFragment.class, InstanceEditorFragment.TAG, null);
            });
        });
        dialog.show();
    }

    private void openGameDirectory() {
        Instance instance = Instances.loadSelectedInstance();
        if (instance == null) {
            Toast.makeText(requireContext(), R.string.no_instance, Toast.LENGTH_LONG).show();
            return;
        }
        File gameDirectory = instance.getGameDirectory();
        if (FileUtils.ensureDirectorySilently(gameDirectory)) openPath(requireContext(), gameDirectory, false);
        else Toast.makeText(requireContext(), R.string.gamedir_open_failed, Toast.LENGTH_LONG).show();
    }

    private void openModsFolder() {
        Instance instance = Instances.loadSelectedInstance();
        if (instance == null) {
            Toast.makeText(requireContext(), R.string.no_instance, Toast.LENGTH_LONG).show();
            return;
        }
        File modsDirectory = new File(instance.getGameDirectory(), "mods");
        if (FileUtils.ensureDirectorySilently(modsDirectory)) {
            openPath(requireContext(), modsDirectory, false);
        } else {
            Toast.makeText(requireContext(), R.string.gamedir_open_failed, Toast.LENGTH_LONG).show();
        }
    }

    private void runInstallerWithConfirmation() {
        if (ProgressKeeper.getTaskCount() == 0) mModInstallerLauncher.launch(null);
        else Toast.makeText(requireContext(), R.string.tasks_ongoing, Toast.LENGTH_LONG).show();
    }

    private void showAboutDialog() {
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.ch_about_title)
                .setMessage(R.string.ch_about_message)
                .setPositiveButton(R.string.ch_github, (dialog, which) -> Tools.openURL(requireActivity(), "https://github.com/CrazeStudio/CrazeLauncher"))
                .setNegativeButton(android.R.string.ok, null)
                .show();
    }
}
