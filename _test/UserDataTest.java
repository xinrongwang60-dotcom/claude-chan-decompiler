import cn.wxr.decompiler.core.UserData;
public class UserDataTest {
    public static void main(String[] a) {
        if (a.length > 0 && "add".equals(a[0])) {
            UserData.Bookmark b = new UserData.Bookmark();
            b.input = "D:\\demo\\app.jar"; b.rel = "com/demo/A.java"; b.line = 42;
            b.label = "A.java"; b.note = "初始化逻辑";
            UserData.addBookmark(b);
            UserData.addSearch("onCreate", "忽略大小写 方法");
            System.out.println("ADDED");
        }
        System.out.println("bookmarks=" + UserData.bookmarks().size());
        for (UserData.Bookmark b : UserData.bookmarks())
            System.out.println("  " + b.input + " | " + b.rel + ":" + b.line + " | " + b.note);
        System.out.println("searches=" + UserData.searches().size());
        for (UserData.SearchRec s : UserData.searches()) System.out.println("  " + s.query + " [" + s.flags + "]");
    }
}
