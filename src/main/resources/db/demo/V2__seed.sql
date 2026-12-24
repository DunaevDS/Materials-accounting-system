INSERT INTO app_users (username, password_hash) VALUES
  ('admin', '{bcrypt}$2a$10$dXJ3SW6G7P50lGmMkkmwe.20cQQubK3.HZWzG3YB1tlRy.fqvM/BG'),
  ('approver', '{bcrypt}$2a$10$dXJ3SW6G7P50lGmMkkmwe.20cQQubK3.HZWzG3YB1tlRy.fqvM/BG'),
  ('requester', '{bcrypt}$2a$10$dXJ3SW6G7P50lGmMkkmwe.20cQQubK3.HZWzG3YB1tlRy.fqvM/BG');

INSERT INTO app_user_roles (user_id, role)
SELECT id, upper(username) FROM app_users WHERE username IN ('admin', 'approver', 'requester');

INSERT INTO materials (code, name, unit, balance, unit_price) VALUES
  ('MAT-001', 'Сталь листовая', 'кг', 1000.0000, 120.5000),
  ('MAT-002', 'Цемент М500', 'кг', 500.0000, 9.9000),
  ('MAT-003', 'Кабель ВВГ 3x2.5', 'м', 250.0000, 85.0000);
