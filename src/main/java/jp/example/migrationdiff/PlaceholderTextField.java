package jp.example.migrationdiff;

import javax.swing.Icon;
import javax.swing.JTextField;
import javax.swing.UIManager;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;

/** 空欄かつ非フォーカス時にプレースホルダ文字列を薄色で重ね描きする {@link JTextField} */
public final class PlaceholderTextField extends JTextField {

    private final String placeholder;

    public PlaceholderTextField(int columns, String placeholder) {
        super(columns);
        this.placeholder = placeholder == null ? "" : placeholder;
        DocumentListener docL = new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                repaint();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                repaint();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                repaint();
            }
        };
        getDocument().addDocumentListener(docL);
        addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent e) {
                repaint();
            }

            @Override
            public void focusLost(FocusEvent e) {
                repaint();
            }
        });
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        if (!getText().isEmpty() || placeholder.isEmpty() || isFocusOwner()) {
            return;
        }
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            Color c = UIManager.getColor("TextField.inactiveForeground");
            if (c == null) {
                c = Color.GRAY;
            }
            g2.setColor(c);
            Insets ins = getInsets();
            FontMetrics fm = g2.getFontMetrics(getFont());
            int x = ins.left + leadingIconExtraWidth();
            g2.drawString(placeholder, x, ins.top + fm.getAscent());
        } finally {
            g2.dispose();
        }
    }

    /**
     * FlatLaf 等が {@code JTextField.leadingIcon} で描くアイコン分。{@link #getInsets()} の左には含まれないため
     * プレースホルダの開始 X に足す。
     */
    private int leadingIconExtraWidth() {
        Object o = getClientProperty("JTextField.leadingIcon");
        if (!(o instanceof Icon icon)) {
            return 0;
        }
        int gap = 4;
        Object gapUi = UIManager.get("TextField.iconTextGap");
        if (gapUi instanceof Number n) {
            gap = Math.max(0, n.intValue());
        }
        Object gapProp = getClientProperty("JTextField.leadingIconTextGap");
        if (gapProp instanceof Number n) {
            gap = Math.max(0, n.intValue());
        }
        return icon.getIconWidth() + gap;
    }
}
