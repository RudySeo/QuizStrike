import styles from "./Avatar.module.css";

type AvatarProps = {
  nickname: string;
  color: "indigo" | "mint" | "orange" | "purple";
};

export function Avatar({ nickname, color }: AvatarProps) {
  return (
    <span className={`${styles.avatar} ${styles[color]}`} aria-hidden="true">
      {Array.from(nickname)[0]}
    </span>
  );
}
