import java.awt.BorderLayout;
import java.io.*;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import javax.swing.*;
import javax.swing.table.DefaultTableModel;

public class SimpleLibrary {

    record Book(String title, String author, int copies) implements Serializable {
        public String toString() { return title + " - " + author; }
    }

    record Member(String id, String name, boolean faculty) implements Serializable {
        public String toString() { return name + " (" + id + ")"; }
    }

    record Loan(Book book, Member member, LocalDate due) implements Serializable {
        long daysLate() {
            return Math.max(0, ChronoUnit.DAYS.between(due, LocalDate.now()));
        }
    }

    static class Data implements Serializable {
        private static final long serialVersionUID = 1L;
        final ArrayList<Book> books = new ArrayList<>();
        final ArrayList<Member> members = new ArrayList<>();
        final ArrayList<Loan> loans = new ArrayList<>();
    }

    static final File FILE = new File("simple-library.dat");

    final Data data = load();
    final JFrame frame = new JFrame("Library");
    final DefaultTableModel books = model("Title", "Author", "Available");
    final DefaultTableModel members = model("ID", "Name", "Type");
    final DefaultTableModel loans = model("Book", "Member", "Due", "Days late");

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new SimpleLibrary().show());
    }

    void show() {
        JTabbedPane tabs = new JTabbedPane();
        JTable bookTable = new JTable(books);
        JTable memberTable = new JTable(members);
        JTable loanTable = new JTable(loans);

        tabs.addTab("Books", tab(bookTable,
                button("Add", this::addBook),
                button("Remove", () -> removeBook(selected(bookTable)))));
        tabs.addTab("Members", tab(memberTable,
                button("Add", this::addMember),
                button("Remove", () -> removeMember(selected(memberTable)))));
        tabs.addTab("Loans", tab(loanTable,
                button("Borrow", this::borrow),
                button("Return", () -> giveBack(selected(loanTable)))));

        frame.add(tabs);
        frame.setSize(700, 450);
        frame.setLocationRelativeTo(null);
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        refresh();
        frame.setVisible(true);
    }

    void addBook() {
        JTextField title = new JTextField();
        JTextField author = new JTextField();
        JSpinner copies = new JSpinner(new SpinnerNumberModel(1, 1, 999, 1));
        if (!ask("Add book", "Title", title, "Author", author, "Copies", copies)) return;
        String t = text(title), a = text(author);
        check(data.books.stream().noneMatch(b -> b.title().equalsIgnoreCase(t)
                && b.author().equalsIgnoreCase(a)), "That book is already listed.");
        data.books.add(new Book(t, a, (int) copies.getValue()));
    }

    void addMember() {
        JTextField id = new JTextField();
        JTextField name = new JTextField();
        JCheckBox faculty = new JCheckBox("Faculty member");
        if (!ask("Add member", "University ID", id, "Name", name, faculty)) return;
        String i = text(id), n = text(name);
        check(data.members.stream().noneMatch(m -> m.id().equalsIgnoreCase(i)), "ID already used.");
        data.members.add(new Member(i, n, faculty.isSelected()));
    }

    void removeBook(int row) {
        check(row >= 0, "Select a book first.");
        Book b = data.books.get(row);
        check(available(b) == b.copies(), "This book is on loan.");
        data.books.remove(row);
    }

    void removeMember(int row) {
        check(row >= 0, "Select a member first.");
        Member m = data.members.get(row);
        check(data.loans.stream().noneMatch(l -> l.member().equals(m)), "Member still has books.");
        data.members.remove(row);
    }

    void borrow() {
        check(!data.books.isEmpty() && !data.members.isEmpty(), "Add a book and a member first.");
        JComboBox<Object> member = new JComboBox<>(data.members.toArray());
        JComboBox<Object> book = new JComboBox<>(data.books.toArray());
        JTextField due = new JTextField();
        Runnable suggest = () -> due.setText(LocalDate.now()
                .plusDays(((Member) member.getSelectedItem()).faculty() ? 60 : 14).toString());
        suggest.run();
        member.addActionListener(e -> suggest.run());
        if (!ask("Borrow", "Member", member, "Book", book, "Due date (YYYY-MM-DD)", due)) return;
        LocalDate dueDate;
        try {
            dueDate = LocalDate.parse(text(due));
        } catch (java.time.format.DateTimeParseException e) {
            throw new IllegalStateException("Write the date as YYYY-MM-DD.");
        }
        Member m = (Member) member.getSelectedItem();
        Book b = (Book) book.getSelectedItem();
        var held = data.loans.stream().filter(l -> l.member().equals(m)).toList();
        check(available(b) > 0, "No copies left.");
        check(held.size() < (m.faculty() ? 10 : 3), "Borrowing limit reached.");
        check(held.stream().noneMatch(l -> l.daysLate() > 0), "Member has overdue books.");
        check(held.stream().noneMatch(l -> l.book().equals(b)), "Member already has this book.");
        data.loans.add(new Loan(b, m, dueDate));
    }

    void giveBack(int row) {
        check(row >= 0, "Select a loan first.");
        double fine = data.loans.get(row).daysLate() * 0.50;
        data.loans.remove(row);
        if (fine > 0) message("Collect a late fine of $" + String.format("%.2f", fine));
    }

    long available(Book b) {
        return b.copies() - data.loans.stream().filter(l -> l.book().equals(b)).count();
    }

    void refresh() {
        books.setRowCount(0);
        data.books.forEach(b -> books.addRow(new Object[]{b.title(), b.author(), available(b)}));
        members.setRowCount(0);
        data.members.forEach(m -> members.addRow(new Object[]{m.id(), m.name(),
                m.faculty() ? "Faculty" : "Student"}));
        loans.setRowCount(0);
        data.loans.forEach(l -> loans.addRow(new Object[]{l.book().title(), l.member().name(),
                l.due(), l.daysLate()}));
    }

    JPanel tab(JTable table, JButton add, JButton remove) {
        table.setRowHeight(24);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getTableHeader().setReorderingAllowed(false);
        JPanel buttons = new JPanel();
        buttons.add(add);
        buttons.add(remove);
        var sorter = new javax.swing.table.TableRowSorter<>(table.getModel());
        table.setRowSorter(sorter);
        JTextField search = new JTextField(20);
        search.addCaretListener(e -> sorter.setRowFilter(RowFilter.regexFilter(
                "(?iu)" + java.util.regex.Pattern.quote(search.getText()))));
        JPanel top = new JPanel();
        top.add(new JLabel("Search:"));
        top.add(search);
        JPanel panel = new JPanel(new BorderLayout());
        panel.add(top, BorderLayout.NORTH);
        panel.add(new JScrollPane(table));
        panel.add(buttons, BorderLayout.SOUTH);
        return panel;
    }

    static int selected(JTable table) {
        int row = table.getSelectedRow();
        return row < 0 ? -1 : table.convertRowIndexToModel(row);
    }

    JButton button(String label, Runnable action) {
        JButton button = new JButton(label);
        button.addActionListener(e -> {
            try {
                action.run();
                save();
                refresh();
            } catch (IllegalStateException ex) {
                message(ex.getMessage());
            }
        });
        return button;
    }

    boolean ask(String title, Object... fields) {
        return JOptionPane.showConfirmDialog(frame, fields, title,
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION;
    }

    void message(String text) {
        JOptionPane.showMessageDialog(frame, text);
    }

    static String text(JTextField field) {
        String value = field.getText().trim();
        check(!value.isEmpty(), "Please fill in every field.");
        return value;
    }

    static void check(boolean ok, String error) {
        if (!ok) throw new IllegalStateException(error);
    }

    static DefaultTableModel model(String... columns) {
        return new DefaultTableModel(columns, 0) {
            public boolean isCellEditable(int row, int column) { return false; }
        };
    }

    static Data load() {
        if (!FILE.exists()) return new Data();
        try (var in = new ObjectInputStream(new FileInputStream(FILE))) {
            return (Data) in.readObject();
        } catch (IOException | ClassNotFoundException e) {
            JOptionPane.showMessageDialog(null, "Cannot read " + FILE + ". It was left untouched.");
            throw new IllegalStateException(e);
        }
    }

    void save() {
        File temp = new File(FILE.getPath() + ".tmp");
        try {
            try (var out = new ObjectOutputStream(new FileOutputStream(temp))) {
                out.writeObject(data);
            }
            java.nio.file.Files.move(temp.toPath(), FILE.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            message("NOT SAVED: " + e.getMessage());
        }
    }
}
